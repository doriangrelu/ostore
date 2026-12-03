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

import io.github.doriangrelu.ostore.application.port.out.BlobPurgeQueue;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.domain.exception.ConcurrentObjectUpdateException;
import io.github.doriangrelu.ostore.domain.exception.ObjectLockedException;
import io.github.doriangrelu.ostore.domain.model.ObjectSummary;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.domain.model.vo.BucketUsage;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectStatus;
import io.github.doriangrelu.ostore.infrastructure.persistence.entity.StoredObjectEntity;
import io.github.doriangrelu.ostore.infrastructure.persistence.projection.ObjectSummaryRow;
import io.github.doriangrelu.ostore.infrastructure.persistence.repository.StoredObjectEntityRepository;
import io.github.doriangrelu.ostore.infrastructure.properties.PurgeProperties;
import java.sql.Types;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.jdbc.core.convert.JdbcConverter;
import org.springframework.data.jdbc.core.mapping.JdbcValue;
import org.springframework.data.relational.core.conversion.DbActionExecutionException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptateur du port {@link ObjectRepository} sur Spring Data JDBC. Les opérations en plusieurs étapes sont
 * transactionnelles et rejoignent l'unité de travail appelante s'il y en a une. La clôture d'une transaction
 * (commit, annulation, expiration) s'écrit en ordres ensemblistes et en lots JDBC, sans un ordre par objet sous le
 * verrou de la transaction ; les identifiants y sont convertis par le {@link JdbcConverter}, selon le SGBD.
 */
@Repository
public class JdbcObjectRepository implements ObjectRepository {

    private static final String PENDING = ObjectStatus.PENDING.name();
    private static final String UPDATE_COMMITTED = """
            UPDATE OST_OBJECT SET OBJECT_NAME = :objectName, DRIVER_ID = :driverId, BLOB_PATH = :blobPath,
                SIZE_BYTES = :sizeBytes, ETAG = :etag, CONTENT_TYPE = :contentType, STATUS = :status,
                TRANSACTION_ID = :transactionId, REPLACES_OBJECT_ID = NULL, UPDATED_AT = :updatedAt,
                STORAGE_REVISION = :storageRevision,
                VERSION = VERSION + 1
            WHERE ID = :id""";
    private static final String INSERT_METADATA =
            "INSERT INTO OST_OBJECT_METADATA (OBJECT_ID, NAME, VALUE) VALUES (:objectId, :name, :value)";

    private static final Logger LOG = LoggerFactory.getLogger(JdbcObjectRepository.class);

    private final StoredObjectEntityRepository entities;
    private final BlobPurgeQueue purgeQueue;
    private final NamedParameterJdbcOperations jdbc;
    private final JdbcConverter converter;
    private final PurgeProperties purge;
    private final Clock clock;

    public JdbcObjectRepository(
            StoredObjectEntityRepository entities,
            BlobPurgeQueue purgeQueue,
            NamedParameterJdbcOperations jdbc,
            JdbcConverter converter,
            PurgeProperties purge,
            Clock clock) {
        this.entities = entities;
        this.purgeQueue = purgeQueue;
        this.jdbc = jdbc;
        this.converter = converter;
        this.purge = purge;
        this.clock = clock;
    }

    /**
     * Un second remplacement en attente du même objet viole l'unicité de {@code REPLACES_OBJECT_ID} : filet de
     * sécurité derrière le verrou de l'objet, traduit en conflit métier plutôt qu'en erreur serveur.
     */
    @Override
    public StoredObject insert(StoredObject object) {
        try {
            return entities.save(StoredObjectEntity.newRow(object)).toDomain();
        } catch (DuplicateKeyException | DbActionExecutionException e) {
            if (object.replaces() != null && isDuplicateKey(e)) {
                throw new ObjectLockedException(object.publicId());
            }
            throw e;
        }
    }

    @Override
    public Optional<StoredObject> lock(UUID id) {
        return entities.findLockedById(id).map(StoredObjectEntity::toDomain);
    }

    @Override
    @Transactional
    public StoredObject replace(StoredObject updated) {
        var current = entities.findById(updated.id())
                .orElseThrow(() -> new ConcurrentObjectUpdateException(updated.publicId()));
        try {
            var saved = entities.save(current.updatedWith(updated));
            purgeQueue.schedule(current.blobLocation());
            return saved.toDomain();
        } catch (OptimisticLockingFailureException e) {
            throw new ConcurrentObjectUpdateException(updated.publicId());
        } catch (DbActionExecutionException e) {
            if (e.getCause() instanceof OptimisticLockingFailureException) {
                throw new ConcurrentObjectUpdateException(updated.publicId());
            }
            throw e;
        }
    }

    @Override
    public Optional<StoredObject> find(UUID id) {
        return entities.findById(id).map(StoredObjectEntity::toDomain);
    }

    @Override
    public Optional<StoredObject> findPendingReplacement(UUID objectId) {
        return entities.findByReplacesObjectId(objectId).map(StoredObjectEntity::toDomain);
    }

    @Override
    public boolean moveBlob(UUID objectId, BlobLocation expected, StoredObject.Content moved) {
        return entities.moveBlob(
                        objectId,
                        expected.driverId(),
                        expected.path(),
                        moved.blob().driverId(),
                        moved.blob().path(),
                        moved.storageRevision())
                == 1;
    }

    @Override
    public List<ObjectSummary> list(UUID bucketId, @Nullable String namePrefix, Optional<UUID> after, int limit) {
        List<ObjectSummaryRow> rows;
        if (namePrefix == null || namePrefix.isEmpty()) {
            rows = after.map(id -> entities.listAfter(bucketId, id, limit))
                    .orElseGet(() -> entities.listFirst(bucketId, limit));
        } else {
            var pattern = escapeLike(namePrefix) + "%";
            rows = after.map(id -> entities.listAfterByName(bucketId, pattern, id, limit))
                    .orElseGet(() -> entities.listFirstByName(bucketId, pattern, limit));
        }
        return summaries(rows);
    }

    @Override
    public List<ObjectSummary> listByTransaction(UUID transactionId, Optional<UUID> after, int limit) {
        return summaries(after.map(id -> entities.listAfterByTransaction(transactionId, id, limit))
                .orElseGet(() -> entities.listFirstByTransaction(transactionId, limit)));
    }

    @Override
    public long countByTransaction(UUID transactionId) {
        return entities.countByTransactionId(transactionId);
    }

    @Override
    public List<StoredObject> findPendingReplacements(UUID transactionId) {
        return entities.findByTransactionIdAndStatusAndReplacesObjectIdIsNotNull(transactionId, PENDING).stream()
                .map(StoredObjectEntity::toDomain)
                .toList();
    }

    @Override
    public Map<UUID, StoredObject> lockReplacementTargets(UUID transactionId) {
        return entities.lockReplacementTargets(transactionId).stream()
                .map(StoredObjectEntity::toDomain)
                .collect(Collectors.toMap(StoredObject::id, Function.identity()));
    }

    @Override
    @Transactional
    public void commitReplacements(UUID transactionId, List<StoredObject> committed) {
        var now = clock.instant();
        // Dans cet ordre : les deux premiers ordres retrouvent les objets visés par les lignes internes.
        entities.scheduleReplacedBlobsForPurge(transactionId, purge.scheduledPurgeAt(now), now);
        entities.deleteReplacementMetadata(transactionId);
        entities.deleteReplacementRows(transactionId);
        var updated = jdbc.batchUpdate(
                UPDATE_COMMITTED, committed.stream().map(this::committedRow).toArray(SqlParameterSource[]::new));
        if (Arrays.stream(updated).anyMatch(count -> count == 0)) {
            throw new IllegalStateException("a replaced object disappeared during the commit of " + transactionId);
        }
        jdbc.batchUpdate(
                INSERT_METADATA, committed.stream().flatMap(this::metadataRows).toArray(SqlParameterSource[]::new));
    }

    @Override
    public void activatePending(UUID transactionId) {
        entities.activatePending(transactionId);
    }

    @Override
    @Transactional
    public void deletePending(UUID transactionId) {
        var now = clock.instant();
        entities.schedulePendingBlobsForPurge(transactionId, purge.scheduledPurgeAt(now), now);
        entities.deletePendingMetadata(transactionId);
        entities.deletePendingRows(transactionId);
    }

    @Override
    @Transactional
    public void delete(StoredObject object) {
        try {
            entities.findById(object.id()).ifPresent(this::deleteAndPurge);
        } catch (OptimisticLockingFailureException e) {
            // Blob déplacé entre la lecture et la suppression (migration, ADR-0019 §3) : seul son chemin a changé, la
            // suppression demandée reste valable ; elle est refaite sur la ligne relue, dont le blob est purgé.
            LOG.debug("Object {} changed while being deleted, deleting it again", object.id(), e);
            entities.findById(object.id()).ifPresent(this::deleteAndPurge);
        }
    }

    @Override
    public BucketUsage usageOf(UUID bucketId) {
        return entities.usageOf(bucketId).toDomain();
    }

    @Override
    public boolean existsInBucket(UUID bucketId) {
        return entities.existsByBucketId(bucketId);
    }

    private static boolean isDuplicateKey(RuntimeException e) {
        return e instanceof DuplicateKeyException || e.getCause() instanceof DuplicateKeyException;
    }

    private SqlParameterSource committedRow(StoredObject object) {
        return new MapSqlParameterSource()
                .addValue("id", sqlValue(object.id()))
                .addValue(
                        "objectName",
                        object.name() == null ? null : object.name().value(),
                        Types.VARCHAR)
                .addValue("driverId", object.blob().driverId())
                .addValue("blobPath", object.blob().path())
                .addValue("sizeBytes", object.size())
                .addValue("etag", object.etag())
                .addValue("contentType", object.contentType())
                .addValue("status", object.status().name())
                .addValue("transactionId", sqlValue(object.transactionId()))
                .addValue("updatedAt", sqlValue(object.updatedAt()))
                .addValue("storageRevision", object.storageRevision());
    }

    private Stream<SqlParameterSource> metadataRows(StoredObject object) {
        var objectId = sqlValue(object.id());
        return object.metadata().entries().entrySet().stream().map(entry -> new MapSqlParameterSource()
                .addValue("objectId", objectId)
                .addValue("name", entry.getKey())
                .addValue("value", entry.getValue()));
    }

    /**
     * Valeur prête pour JDBC, convertie comme Spring Data le fait (UUID en {@code RAW(16)} sur Oracle, dates UTC) ;
     * une valeur typée par le convertisseur ({@link JdbcValue}) est déballée.
     */
    private @Nullable Object sqlValue(@Nullable Object value) {
        return JdbcValues.write(converter, value);
    }

    private void deleteAndPurge(StoredObjectEntity entity) {
        entities.delete(entity);
        purgeQueue.schedule(entity.blobLocation());
    }

    private static List<ObjectSummary> summaries(List<ObjectSummaryRow> rows) {
        return rows.stream().map(ObjectSummaryRow::toDomain).toList();
    }

    private static String escapeLike(String prefix) {
        return prefix.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
