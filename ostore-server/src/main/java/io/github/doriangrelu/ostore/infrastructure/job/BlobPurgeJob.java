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
package io.github.doriangrelu.ostore.infrastructure.job;

import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.driver.spi.model.BlobPath;
import io.github.doriangrelu.ostore.infrastructure.properties.PurgeProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Supprime physiquement les blobs planifiés dans {@code OST_BLOB_PURGE} (ADR-0006).
 *
 * <ul>
 *   <li><b>Sûr en cluster</b> : un lot borné en SQL est lu sans verrou, puis chaque ligne est réservée par une
 *       mise à jour conditionnelle (bail de quelques minutes) : une seule instance l'obtient, et plusieurs
 *       instances se partagent la file sans coordination (ADR-0006, révision du 2026-11-30).
 *   <li><b>Hors transaction</b> : la suppression du blob (parfois un appel réseau) ne tient ni connexion ni verrou
 *       en base.
 *   <li><b>Idempotent</b> : supprimer un blob absent n'est pas une erreur.
 *   <li><b>Rejoué</b> : un échec repousse la tentative (backoff exponentiel borné) et conserve l'erreur.
 * </ul>
 */
@Component
public class BlobPurgeJob {

    private static final Logger LOG = LoggerFactory.getLogger(BlobPurgeJob.class);
    private static final Duration FIRST_RETRY_DELAY = Duration.ofSeconds(30);
    private static final Duration LEASE = Duration.ofMinutes(5);
    private static final int MAX_ERROR_LENGTH = 1000;

    private final JdbcTemplate jdbc;
    private final StorageDrivers drivers;
    private final PurgeProperties properties;
    private final Clock clock;

    public BlobPurgeJob(DataSource dataSource, StorageDrivers drivers, PurgeProperties properties, Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.drivers = drivers;
        this.properties = properties;
        this.clock = clock;
    }

    /** Traite les lots échus jusqu'à épuisement de la file, ou jusqu'à un lot sans aucune ligne obtenue. */
    @Scheduled(
            fixedDelayString = "${ostore.purge.interval:PT30S}",
            initialDelayString = "${ostore.purge.interval:PT30S}")
    public void purgeDueBlobs() {
        List<PurgeTask> due;
        int claimed;
        do {
            var now = clock.instant();
            due = findDue(now);
            claimed = 0;
            for (var task : due) {
                if (claim(task)) {
                    purge(task);
                    claimed++;
                }
            }
        } while (due.size() == properties.batchSize() && claimed > 0);
    }

    /** Lot de lignes échues, borné en SQL et lu sans verrou (Oracle refuse {@code FETCH FIRST} avec un verrou). */
    private List<PurgeTask> findDue(Instant now) {
        return jdbc.query(
                """
                SELECT ID, DRIVER_ID, BLOB_PATH, ATTEMPTS FROM OST_BLOB_PURGE
                WHERE NOT_BEFORE <= ? ORDER BY NOT_BEFORE FETCH FIRST ? ROWS ONLY""",
                (row, _) -> new PurgeTask(
                        row.getLong("ID"),
                        row.getString("DRIVER_ID"),
                        row.getString("BLOB_PATH"),
                        row.getInt("ATTEMPTS")),
                utc(now),
                properties.batchSize());
    }

    /**
     * Réserve une ligne par une mise à jour conditionnelle, atomique et validée aussitôt : une seule instance
     * l'obtient, sans verrou tenu pendant la suppression du blob. Si l'instance s'arrête ensuite, la ligne revient
     * à l'échéance du bail. La date de première prise en charge interdit désormais d'annuler une intention de purge.
     */
    private boolean claim(PurgeTask task) {
        var now = clock.instant();
        return jdbc.update("""
                        UPDATE OST_BLOB_PURGE SET NOT_BEFORE = ?, CLAIMED_AT = COALESCE(CLAIMED_AT, ?)
                        WHERE ID = ? AND NOT_BEFORE <= ?""", utc(now.plus(LEASE)), utc(now), task.id(), utc(now)) == 1;
    }

    /** Supprime le blob hors de toute transaction SQL, puis la ligne ; en cas d'échec, la repousse. */
    private void purge(PurgeTask task) {
        try {
            drivers.driver(task.driverId()).delete(new BlobPath(task.path()));
            jdbc.update("DELETE FROM OST_BLOB_PURGE WHERE ID = ?", task.id());
        } catch (RuntimeException e) {
            int attempts = task.attempts() + 1;
            var retryAt = clock.instant().plus(backoff(attempts));
            LOG.warn(
                    "Purge of blob {} on driver {} failed (attempt {}), retry at {}",
                    task.path(),
                    task.driverId(),
                    attempts,
                    retryAt,
                    e);
            jdbc.update(
                    "UPDATE OST_BLOB_PURGE SET ATTEMPTS = ?, NOT_BEFORE = ?, LAST_ERROR = ? WHERE ID = ?",
                    attempts,
                    utc(retryAt),
                    truncate(String.valueOf(e.getMessage())),
                    task.id());
        }
    }

    private Duration backoff(int attempts) {
        var delay = FIRST_RETRY_DELAY.multipliedBy(1L << Math.min(attempts - 1, 20));
        return delay.compareTo(properties.maxBackoff()) > 0 ? properties.maxBackoff() : delay;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static String truncate(String message) {
        return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH);
    }

    /** Ligne de la file de purge. */
    private record PurgeTask(long id, String driverId, String path, int attempts) {}
}
