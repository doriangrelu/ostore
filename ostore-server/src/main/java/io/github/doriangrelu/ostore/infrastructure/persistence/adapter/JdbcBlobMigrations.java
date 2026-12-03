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

import io.github.doriangrelu.ostore.application.port.out.BlobMigrations;
import io.github.doriangrelu.ostore.application.result.BucketMigration;
import io.github.doriangrelu.ostore.domain.model.StorageMigrationMode;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.infrastructure.properties.MigrationProperties;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.jdbc.core.convert.JdbcConverter;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * File des blobs à déplacer ({@code OST_BLOB_MIGRATION}) et suivi par bucket ({@code OST_BUCKET_MIGRATION}),
 * ADR-0019 §3. Les opérations du job (lot échu, bail, issue d'une tentative) sont réservées au job de migration.
 */
@Repository
public class JdbcBlobMigrations implements BlobMigrations {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcBlobMigrations.class);

    private static final int MAX_ERROR_LENGTH = 1000;

    /** Échéance d'une ligne abandonnée après trop d'échecs : jamais relue par les lots. */
    private static final Instant NEVER = Instant.parse("9999-12-31T00:00:00Z");

    private final JdbcClient jdbc;
    private final JdbcConverter converter;
    private final MigrationProperties properties;

    public JdbcBlobMigrations(JdbcClient jdbc, JdbcConverter converter, MigrationProperties properties) {
        this.jdbc = jdbc;
        this.converter = converter;
        this.properties = properties;
    }

    @Override
    public void record(UUID bucketId, StorageMigrationMode mode, long revision, Instant now) {
        forget(bucketId);
        // « Nouveaux blobs seulement » n'a rien à déplacer : terminé dès le changement.
        var finishedAt = mode == StorageMigrationMode.NEW_BLOBS_ONLY ? utc(now) : null;
        jdbc.sql("""
                        INSERT INTO OST_BUCKET_MIGRATION
                            (BUCKET_ID, MIGRATION_MODE, STORAGE_REVISION, MOVED_COUNT, STARTED_AT, FINISHED_AT)
                        VALUES (:bucketId, :mode, :revision, 0, :now, :finishedAt)""")
                .param("bucketId", id(bucketId))
                .param("mode", mode.name())
                .param("revision", revision)
                .param("now", utc(now))
                .param("finishedAt", finishedAt, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    @Override
    public void enqueueOutdated(UUID bucketId, long revision, Instant now) {
        // Une relance reprend aussi les blobs abandonnés après trop d'échecs.
        jdbc.sql("""
                        UPDATE OST_BLOB_MIGRATION SET ATTEMPTS = 0, NOT_BEFORE = :now, LAST_ERROR = NULL
                        WHERE BUCKET_ID = :bucketId""").param("now", utc(now)).param("bucketId", id(bucketId)).update();
        insertOutdated(bucketId, revision, now);
        finishIfEmpty(bucketId, now);
    }

    /**
     * Une seule instruction, sans effet si le bucket ne migre pas à l'accès vers une révision plus récente : la
     * lecture ne coûte qu'un {@code INSERT … SELECT}. Deux lectures simultanées se disputent la clé primaire, la
     * perdante n'a rien à faire ; tout autre échec est tracé sans interrompre la lecture.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueueOnAccess(StoredObject object, Instant now) {
        if (object.isPending() || object.replaces() != null) {
            return;
        }
        try {
            jdbc.sql("""
                            INSERT INTO OST_BLOB_MIGRATION (OBJECT_ID, BUCKET_ID, NOT_BEFORE, ATTEMPTS, CREATED_AT)
                            SELECT :objectId, B.BUCKET_ID, :now, 0, :now FROM OST_BUCKET_MIGRATION B
                            WHERE B.BUCKET_ID = :bucketId AND B.MIGRATION_MODE = 'ON_ACCESS'
                            AND B.STORAGE_REVISION > :revision
                            AND NOT EXISTS (SELECT 1 FROM OST_BLOB_MIGRATION M WHERE M.OBJECT_ID = :objectId)""")
                    .param("objectId", id(object.id()))
                    .param("bucketId", id(object.bucketId()))
                    .param("now", utc(now))
                    .param("revision", object.storageRevision())
                    .update();
        } catch (DuplicateKeyException e) {
            LOG.debug("Object {} already queued for migration by a concurrent read", object.id(), e);
        } catch (DataAccessException e) {
            LOG.warn("Object {} could not be queued for migration on access; it stays in place", object.id(), e);
        }
    }

    @Override
    public void clear(UUID bucketId) {
        jdbc.sql("DELETE FROM OST_BLOB_MIGRATION WHERE BUCKET_ID = :bucketId")
                .param("bucketId", id(bucketId))
                .update();
    }

    /**
     * Compte un blob déplacé, s'il l'a été vers la révision de la migration en cours : un déplacement achevé après un
     * nouveau changement ne gonfle pas la progression de celui-ci.
     */
    @Override
    public void recordMoved(UUID bucketId, long revision) {
        jdbc.sql("""
                        UPDATE OST_BUCKET_MIGRATION SET MOVED_COUNT = MOVED_COUNT + 1
                        WHERE BUCKET_ID = :bucketId AND STORAGE_REVISION = :revision
                        AND MIGRATION_MODE <> 'NEW_BLOBS_ONLY'""")
                .param("bucketId", id(bucketId))
                .param("revision", revision)
                .update();
    }

    @Override
    public Optional<BucketMigration> find(UUID bucketId) {
        var bucket = id(bucketId);
        return jdbc.sql("""
                        SELECT MIGRATION_MODE, STORAGE_REVISION, MOVED_COUNT, STARTED_AT, FINISHED_AT,
                            (SELECT COUNT(*) FROM OST_BLOB_MIGRATION WHERE BUCKET_ID = :bucketId AND ATTEMPTS < :max)
                                AS PENDING_COUNT,
                            (SELECT COUNT(*) FROM OST_BLOB_MIGRATION WHERE BUCKET_ID = :bucketId AND ATTEMPTS >= :max)
                                AS FAILED_COUNT
                        FROM OST_BUCKET_MIGRATION WHERE BUCKET_ID = :bucketId""")
                .param("bucketId", bucket)
                .param("max", properties.maxAttempts())
                .query((row, _) -> new BucketMigration(
                        StorageMigrationMode.valueOf(row.getString("MIGRATION_MODE")),
                        row.getLong("STORAGE_REVISION"),
                        row.getLong("PENDING_COUNT"),
                        row.getLong("MOVED_COUNT"),
                        row.getLong("FAILED_COUNT"),
                        row.getObject("STARTED_AT", OffsetDateTime.class).toInstant(),
                        Optional.ofNullable(row.getObject("FINISHED_AT", OffsetDateTime.class))
                                .map(OffsetDateTime::toInstant)
                                .orElse(null)))
                .optional();
    }

    @Override
    public void forget(UUID bucketId) {
        clear(bucketId);
        jdbc.sql("DELETE FROM OST_BUCKET_MIGRATION WHERE BUCKET_ID = :bucketId")
                .param("bucketId", id(bucketId))
                .update();
    }

    /** Lot de lignes échues, encore à tenter, borné en SQL et lu sans verrou. */
    public List<MigrationTask> findDue(Instant now) {
        return jdbc.sql("""
                        SELECT OBJECT_ID, BUCKET_ID, ATTEMPTS FROM OST_BLOB_MIGRATION
                        WHERE NOT_BEFORE <= :now AND ATTEMPTS < :max ORDER BY NOT_BEFORE FETCH FIRST :limit ROWS ONLY""")
                .param("now", utc(now))
                .param("max", properties.maxAttempts())
                .param("limit", properties.batchSize())
                .query((row, _) -> new MigrationTask(
                        JdbcValues.readUuid(converter, row.getObject("OBJECT_ID")),
                        JdbcValues.readUuid(converter, row.getObject("BUCKET_ID")),
                        row.getInt("ATTEMPTS"),
                        null))
                .list();
    }

    /**
     * Réserve une ligne jusqu'à {@code leaseUntil} par une mise à jour conditionnelle : une seule instance l'obtient.
     * L'échéance du bail identifie ensuite cette réservation : une ligne remise en file entre-temps (nouveau
     * changement de réglages) n'est ni retirée ni modifiée par l'issue de cette tentative.
     *
     * @return la tâche réservée, ou vide si une autre instance l'a prise
     */
    public Optional<MigrationTask> claim(MigrationTask task, Instant now, Instant leaseUntil) {
        var lease = leaseUntil.truncatedTo(ChronoUnit.MICROS);
        var claimed = jdbc.sql("""
                        UPDATE OST_BLOB_MIGRATION SET NOT_BEFORE = :lease
                        WHERE OBJECT_ID = :objectId AND NOT_BEFORE <= :now AND ATTEMPTS < :max""")
                        .param("lease", utc(lease))
                        .param("objectId", id(task.objectId()))
                        .param("now", utc(now))
                        .param("max", properties.maxAttempts())
                        .update()
                == 1;
        return claimed ? Optional.of(task.leasedUntil(lease)) : Optional.empty();
    }

    /** Tentative aboutie : la ligne réservée est retirée ; la migration du bucket se termine si sa file est vide. */
    public void done(MigrationTask task, Instant now) {
        jdbc.sql("DELETE FROM OST_BLOB_MIGRATION WHERE OBJECT_ID = :objectId AND NOT_BEFORE = :lease")
                .param("objectId", id(task.objectId()))
                .param("lease", utc(task.lease()))
                .update();
        finishIfEmpty(task.bucketId(), now);
    }

    /** Objet engagé dans une transaction ouverte : revu plus tard, sans compter d'échec. */
    public void postpone(MigrationTask task, Instant notBefore) {
        jdbc.sql(
                        "UPDATE OST_BLOB_MIGRATION SET NOT_BEFORE = :notBefore WHERE OBJECT_ID = :objectId AND NOT_BEFORE = :lease")
                .param("notBefore", utc(notBefore))
                .param("objectId", id(task.objectId()))
                .param("lease", utc(task.lease()))
                .update();
    }

    /**
     * Échec : repoussé, erreur conservée. Au-delà du maximum, la ligne n'est plus tentée (échéance repoussée au
     * lointain, pour que les lots ne la relisent pas) et compte comme échec ; une relance la reprend.
     */
    public void fail(MigrationTask task, int attempts, Instant retryAt, String error, Instant now) {
        var notBefore = attempts >= properties.maxAttempts() ? NEVER : retryAt;
        jdbc.sql("""
                        UPDATE OST_BLOB_MIGRATION SET ATTEMPTS = :attempts, NOT_BEFORE = :notBefore, LAST_ERROR = :error
                        WHERE OBJECT_ID = :objectId AND NOT_BEFORE = :lease""")
                .param("attempts", attempts)
                .param("notBefore", utc(notBefore))
                .param("error", error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH))
                .param("objectId", id(task.objectId()))
                .param("lease", utc(task.lease()))
                .update();
        finishIfEmpty(task.bucketId(), now);
    }

    /** Met en file les objets du bucket écrits sous une révision antérieure, s'ils n'y sont pas déjà. */
    private void insertOutdated(UUID bucketId, long revision, Instant now) {
        jdbc.sql("""
                        INSERT INTO OST_BLOB_MIGRATION (OBJECT_ID, BUCKET_ID, NOT_BEFORE, ATTEMPTS, CREATED_AT)
                        SELECT O.ID, O.BUCKET_ID, :now, 0, :now FROM OST_OBJECT O
                        WHERE O.BUCKET_ID = :bucketId AND O.REPLACES_OBJECT_ID IS NULL AND O.STORAGE_REVISION < :revision
                        AND NOT EXISTS (SELECT 1 FROM OST_BLOB_MIGRATION M WHERE M.OBJECT_ID = O.ID)""")
                .param("now", utc(now))
                .param("bucketId", id(bucketId))
                .param("revision", revision)
                .update();
    }

    /**
     * Termine une migration complète quand plus aucune ligne n'est à tenter. Avant, les objets encore écrits sous une
     * révision antérieure sont remis en file : un dépôt commencé avant le changement et enregistré après lui ne doit
     * pas échapper à la migration.
     */
    private void finishIfEmpty(UUID bucketId, Instant now) {
        var bucket = id(bucketId);
        var running = jdbc.sql("""
                        SELECT STORAGE_REVISION FROM OST_BUCKET_MIGRATION
                        WHERE BUCKET_ID = :bucketId AND MIGRATION_MODE = 'FULL' AND FINISHED_AT IS NULL""").param("bucketId", bucket).query(Long.class).optional();
        if (running.isEmpty()) {
            return;
        }
        insertOutdated(bucketId, running.get(), now);
        jdbc.sql("""
                        UPDATE OST_BUCKET_MIGRATION SET FINISHED_AT = :now
                        WHERE BUCKET_ID = :bucketId AND FINISHED_AT IS NULL AND MIGRATION_MODE = 'FULL'
                        AND NOT EXISTS (SELECT 1 FROM OST_BLOB_MIGRATION WHERE BUCKET_ID = :bucketId AND ATTEMPTS < :max)""")
                .param("now", utc(now))
                .param("bucketId", bucket)
                .param("max", properties.maxAttempts())
                .update();
    }

    private Object id(UUID uuid) {
        return java.util.Objects.requireNonNull(JdbcValues.write(converter, uuid));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    /**
     * Ligne de la file.
     *
     * @param objectId objet à déplacer
     * @param bucketId son bucket
     * @param attempts échecs déjà comptés
     * @param lease échéance du bail de la réservation en cours, qui l'identifie ; {@code null} avant réservation
     */
    public record MigrationTask(
            UUID objectId,
            UUID bucketId,
            int attempts,
            @Nullable Instant lease) {

        MigrationTask leasedUntil(Instant until) {
            return new MigrationTask(objectId, bucketId, attempts, until);
        }
    }
}
