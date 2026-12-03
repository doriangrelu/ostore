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

import io.github.doriangrelu.ostore.application.port.in.BlobMigrationUseCases;
import io.github.doriangrelu.ostore.application.result.MigrationOutcome;
import io.github.doriangrelu.ostore.infrastructure.persistence.adapter.JdbcBlobMigrations;
import io.github.doriangrelu.ostore.infrastructure.persistence.adapter.JdbcBlobMigrations.MigrationTask;
import io.github.doriangrelu.ostore.infrastructure.properties.MigrationProperties;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Déplace les blobs mis en file dans {@code OST_BLOB_MIGRATION} vers les réglages de stockage actuels de leur
 * bucket (ADR-0019 §3), sur le modèle du job de purge (ADR-0006) :
 *
 * <ul>
 *   <li><b>Sûr en cluster</b> : chaque ligne est réservée par une mise à jour conditionnelle (bail) ;
 *   <li><b>Hors transaction</b> pendant la copie du blob ;
 *   <li><b>Rejoué</b> : un échec repousse la tentative (backoff exponentiel borné) et conserve l'erreur ; au-delà
 *       du maximum, le blob reste à son ancien chemin, lisible, et compte comme échec.
 * </ul>
 */
@Component
public class BlobMigrationJob {

    private static final Logger LOG = LoggerFactory.getLogger(BlobMigrationJob.class);
    private static final Duration FIRST_RETRY_DELAY = Duration.ofSeconds(30);

    private final JdbcBlobMigrations queue;
    private final BlobMigrationUseCases migrations;
    private final MigrationProperties properties;
    private final Clock clock;

    public BlobMigrationJob(
            JdbcBlobMigrations queue, BlobMigrationUseCases migrations, MigrationProperties properties, Clock clock) {
        this.queue = queue;
        this.migrations = migrations;
        this.properties = properties;
        this.clock = clock;
    }

    /** Traite les lots échus jusqu'à épuisement de la file, ou jusqu'à un lot sans aucune ligne obtenue. */
    @Scheduled(
            fixedDelayString = "${ostore.migration.interval:PT30S}",
            initialDelayString = "${ostore.migration.interval:PT30S}")
    public void migrateDueBlobs() {
        int found;
        int claimed;
        do {
            var now = clock.instant();
            var due = queue.findDue(now);
            found = due.size();
            claimed = 0;
            for (var task : due) {
                var leased = queue.claim(task, now, now.plus(properties.lease()));
                if (leased.isPresent()) {
                    migrate(leased.get());
                    claimed++;
                }
            }
        } while (found == properties.batchSize() && claimed > 0);
    }

    private void migrate(MigrationTask task) {
        try {
            var outcome = migrations.migrate(task.objectId());
            if (outcome == MigrationOutcome.POSTPONED) {
                queue.postpone(task, clock.instant().plus(properties.postponeDelay()));
            } else {
                queue.done(task, clock.instant());
            }
        } catch (RuntimeException e) {
            int attempts = task.attempts() + 1;
            var retryAt = clock.instant().plus(backoff(attempts));
            LOG.warn(
                    "Migration of the blob of object {} failed (attempt {} of {}), retry at {}",
                    task.objectId(),
                    attempts,
                    properties.maxAttempts(),
                    retryAt,
                    e);
            queue.fail(task, attempts, retryAt, String.valueOf(e.getMessage()), clock.instant());
        }
    }

    private Duration backoff(int attempts) {
        var delay = FIRST_RETRY_DELAY.multipliedBy(1L << Math.min(attempts - 1, 20));
        return delay.compareTo(properties.maxBackoff()) > 0 ? properties.maxBackoff() : delay;
    }
}
