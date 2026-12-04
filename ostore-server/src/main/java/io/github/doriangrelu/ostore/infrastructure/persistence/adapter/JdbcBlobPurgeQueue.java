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
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.infrastructure.properties.PurgeProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * File de purge en base ({@code OST_BLOB_PURGE}). Une purge planifiée fait partie de la transaction de l'appelant :
 * elle n'a lieu que si le remplacement ou la suppression est validé. Une intention de purge, au contraire, est
 * validée aussitôt : elle doit survivre à un arrêt du serveur entre l'écriture du blob et l'enregistrement de son
 * objet. Elle est retrouvée par l'emplacement du blob, unique ({@code IX_OST_BLOB_PURGE_BLOB}).
 */
@Repository
public class JdbcBlobPurgeQueue implements BlobPurgeQueue {

    private final JdbcClient jdbc;
    private final PurgeProperties properties;
    private final Clock clock;

    public JdbcBlobPurgeQueue(JdbcClient jdbc, PurgeProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void schedule(BlobLocation location) {
        insert(location, properties.scheduledPurgeAt(clock.instant()));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reserve(BlobLocation location) {
        insert(location, clock.instant().plus(properties.orphanDelay()));
    }

    @Override
    public boolean cancel(BlobLocation location) {
        return jdbc.sql("""
                        DELETE FROM OST_BLOB_PURGE
                        WHERE DRIVER_ID = :driverId AND BLOB_PATH = :path AND CLAIMED_AT IS NULL""")
                        .param("driverId", location.driverId())
                        .param("path", location.path())
                        .update()
                == 1;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(BlobLocation location) {
        jdbc.sql("""
                        UPDATE OST_BLOB_PURGE SET NOT_BEFORE = :now
                        WHERE DRIVER_ID = :driverId AND BLOB_PATH = :path""")
                .param("now", utc(clock.instant()))
                .param("driverId", location.driverId())
                .param("path", location.path())
                .update();
    }

    /**
     * Ligne de purge ; la clôture d'une transaction écrit la même en ensembliste (StoredObjectEntityRepository, et
     * JdbcUploadRepository pour les parties de ses envois ouverts).
     */
    private void insert(BlobLocation location, Instant notBefore) {
        jdbc.sql("""
                        INSERT INTO OST_BLOB_PURGE (DRIVER_ID, BLOB_PATH, NOT_BEFORE, ATTEMPTS, CREATED_AT)
                        VALUES (:driverId, :path, :notBefore, 0, :now)""")
                .param("driverId", location.driverId())
                .param("path", location.path())
                .param("notBefore", utc(notBefore))
                .param("now", utc(clock.instant()))
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
