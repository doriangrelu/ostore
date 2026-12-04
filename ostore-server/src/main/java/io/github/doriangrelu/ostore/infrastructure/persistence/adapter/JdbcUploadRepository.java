/*
 * Copyright 2026 the OStore contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.doriangrelu.ostore.infrastructure.persistence.adapter;

import io.github.doriangrelu.ostore.application.port.out.OpenUploads;
import io.github.doriangrelu.ostore.application.port.out.UploadRepository;
import io.github.doriangrelu.ostore.domain.model.Upload;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.domain.model.vo.UploadStatus;
import io.github.doriangrelu.ostore.infrastructure.persistence.entity.UploadEntity;
import io.github.doriangrelu.ostore.infrastructure.persistence.repository.UploadEntityRepository;
import io.github.doriangrelu.ostore.infrastructure.properties.PurgeProperties;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.core.convert.JdbcConverter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.stereotype.Repository;

/**
 * Adaptateur des ports {@link UploadRepository} et {@link OpenUploads}. L'envoi est un agrégat Spring Data JDBC ; ses
 * parties sont lues et écrites en SQL, une à une, sous le verrou de l'envoi pris par l'appelant. La clôture d'une
 * transaction abandonne ses envois ouverts en ordres ensemblistes. Identifiants et dates y sont convertis selon le SGBD
 * ({@link JdbcValues}, UTC).
 */
@Repository
public class JdbcUploadRepository implements UploadRepository, OpenUploads {

    private static final String OPEN = UploadStatus.OPEN.name();
    private static final String OPEN_OF_TRANSACTION =
            "SELECT ID FROM OST_UPLOAD WHERE TRANSACTION_ID = :transactionId AND STATUS = '" + OPEN + "'";

    private static final String SELECT_PARTS =
            "SELECT PART_NUMBER, DRIVER_ID, BLOB_PATH, SIZE_BYTES, MD5, CREATED_AT FROM OST_UPLOAD_PART";

    private static final String UPDATE_PART = """
            UPDATE OST_UPLOAD_PART SET DRIVER_ID = :driverId, BLOB_PATH = :blobPath, SIZE_BYTES = :sizeBytes,
                MD5 = :md5, CREATED_AT = :createdAt
            WHERE UPLOAD_ID = :uploadId AND PART_NUMBER = :partNumber""";

    private static final String INSERT_PART = """
            INSERT INTO OST_UPLOAD_PART (UPLOAD_ID, PART_NUMBER, DRIVER_ID, BLOB_PATH, SIZE_BYTES, MD5, CREATED_AT)
            VALUES (:uploadId, :partNumber, :driverId, :blobPath, :sizeBytes, :md5, :createdAt)""";

    private final UploadEntityRepository entities;
    private final NamedParameterJdbcOperations jdbc;
    private final JdbcConverter converter;
    private final PurgeProperties purge;
    private final Clock clock;

    public JdbcUploadRepository(
            UploadEntityRepository entities,
            NamedParameterJdbcOperations jdbc,
            JdbcConverter converter,
            PurgeProperties purge,
            Clock clock) {
        this.entities = entities;
        this.jdbc = jdbc;
        this.converter = converter;
        this.purge = purge;
        this.clock = clock;
    }

    @Override
    public Upload insert(Upload upload) {
        return entities.save(UploadEntity.newRow(upload)).toDomain();
    }

    @Override
    public Optional<Upload> find(UUID id) {
        return entities.findById(id).map(UploadEntity::toDomain);
    }

    @Override
    public Optional<Upload> lock(UUID id) {
        return entities.findLockedById(id).map(UploadEntity::toDomain);
    }

    @Override
    public Optional<UploadPart> upsertPart(UUID uploadId, UploadPart part) {
        var replaced = jdbc
                .query(
                        SELECT_PARTS + " WHERE UPLOAD_ID = :uploadId AND PART_NUMBER = :partNumber",
                        partParameters(uploadId, part.partNumber()),
                        JdbcUploadRepository::toPart)
                .stream()
                .findFirst();
        var parameters = partParameters(uploadId, part.partNumber())
                .addValue("driverId", part.blob().driverId())
                .addValue("blobPath", part.blob().path())
                .addValue("sizeBytes", part.size())
                .addValue("md5", part.md5Hex())
                .addValue("createdAt", part.createdAt().atOffset(ZoneOffset.UTC));
        jdbc.update(replaced.isPresent() ? UPDATE_PART : INSERT_PART, parameters);
        return replaced;
    }

    @Override
    public List<UploadPart> parts(UUID uploadId) {
        return jdbc.query(
                SELECT_PARTS + " WHERE UPLOAD_ID = :uploadId ORDER BY PART_NUMBER",
                uploadParameter(uploadId),
                JdbcUploadRepository::toPart);
    }

    @Override
    public long receivedSize(UUID uploadId, int exceptPartNumber) {
        var total = jdbc.queryForObject("""
                SELECT COALESCE(SUM(SIZE_BYTES), 0) FROM OST_UPLOAD_PART
                WHERE UPLOAD_ID = :uploadId AND PART_NUMBER <> :partNumber""", partParameters(uploadId, exceptPartNumber), Long.class);
        return total == null ? 0 : total;
    }

    @Override
    public List<UploadPart> deleteParts(UUID uploadId) {
        var parts = parts(uploadId);
        jdbc.update("DELETE FROM OST_UPLOAD_PART WHERE UPLOAD_ID = :uploadId", uploadParameter(uploadId));
        return parts;
    }

    @Override
    public void markCompleted(UUID uploadId) {
        entities.updateStatus(uploadId, UploadStatus.COMPLETED.name());
    }

    @Override
    public void markAborted(UUID uploadId) {
        entities.updateStatus(uploadId, UploadStatus.ABORTED.name());
    }

    @Override
    public boolean existsForObject(UUID objectId) {
        var count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM OST_UPLOAD WHERE OBJECT_ID = :objectId AND STATUS = '" + OPEN + "'",
                new MapSqlParameterSource("objectId", JdbcValues.write(converter, objectId)),
                Long.class);
        return count != null && count > 0;
    }

    @Override
    public boolean existsInTransaction(UUID transactionId) {
        var count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM (" + OPEN_OF_TRANSACTION + ") OPEN_UPLOADS",
                transactionParameter(transactionId),
                Long.class);
        return count != null && count > 0;
    }

    /**
     * Les envois sont verrouillés d'abord : une partie en cours d'enregistrement (sous le même verrou) est validée
     * avant, et purgée avec les autres. La ligne de purge est celle de {@code JdbcBlobPurgeQueue}, en ensembliste.
     */
    @Override
    public void abortAll(UUID transactionId) {
        var parameters = transactionParameter(transactionId);
        if (jdbc.queryForList(OPEN_OF_TRANSACTION + " FOR UPDATE", parameters).isEmpty()) {
            return;
        }
        var now = clock.instant();
        parameters
                .addValue("notBefore", purge.scheduledPurgeAt(now).atOffset(ZoneOffset.UTC))
                .addValue("now", now.atOffset(ZoneOffset.UTC));
        jdbc.update("""
                INSERT INTO OST_BLOB_PURGE (DRIVER_ID, BLOB_PATH, NOT_BEFORE, ATTEMPTS, CREATED_AT)
                SELECT DRIVER_ID, BLOB_PATH, :notBefore, 0, :now FROM OST_UPLOAD_PART
                WHERE UPLOAD_ID IN (""" + OPEN_OF_TRANSACTION + ")", parameters);
        jdbc.update("DELETE FROM OST_UPLOAD_PART WHERE UPLOAD_ID IN (" + OPEN_OF_TRANSACTION + ")", parameters);
        jdbc.update(
                """
                UPDATE OST_UPLOAD SET STATUS = :aborted, VERSION = VERSION + 1
                WHERE TRANSACTION_ID = :transactionId AND STATUS = :open""", parameters.addValue("aborted", UploadStatus.ABORTED.name()).addValue("open", OPEN));
    }

    private MapSqlParameterSource transactionParameter(UUID transactionId) {
        return new MapSqlParameterSource("transactionId", JdbcValues.write(converter, transactionId));
    }

    private MapSqlParameterSource uploadParameter(UUID uploadId) {
        return new MapSqlParameterSource("uploadId", JdbcValues.write(converter, uploadId));
    }

    private MapSqlParameterSource partParameters(UUID uploadId, int partNumber) {
        return uploadParameter(uploadId).addValue("partNumber", partNumber);
    }

    private static UploadPart toPart(ResultSet row, int rowNumber) throws SQLException {
        return new UploadPart(
                row.getInt("PART_NUMBER"),
                new BlobLocation(row.getString("DRIVER_ID"), row.getString("BLOB_PATH")),
                row.getLong("SIZE_BYTES"),
                row.getString("MD5"),
                row.getObject("CREATED_AT", OffsetDateTime.class).toInstant());
    }
}
