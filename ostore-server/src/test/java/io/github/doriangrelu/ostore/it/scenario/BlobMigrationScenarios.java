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
package io.github.doriangrelu.ostore.it.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.StorageMigration;
import io.github.doriangrelu.ostore.contract.dto.UpdateBucketStorageRequest;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Migration complète des blobs d'un bucket vers de nouveaux réglages de stockage (ADR-0019 §3, mode {@code FULL}). */
public interface BlobMigrationScenarios extends IntegrationScenario {

    Duration MIGRATION_TIMEOUT = Duration.ofSeconds(30);

    @Test
    default void should_move_every_blob_to_the_new_settings() {
        // Given : un bucket et trois objets rangés selon les réglages de son driver
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var ids = List.of(put(name, "a"), put(name, "b"), put(name, "c"));
        var oldBlobs = ids.stream().map(id -> storage().blobOf(id)).toList();

        // When : les réglages changent avec une migration complète
        rest().updateStorage(name, new UpdateBucketStorageRequest("flat", "migrated", StorageMigration.FULL));

        // Then : chaque blob rejoint le nouvel emplacement, le contenu est intact, les anciens blobs sont purgés
        await().atMost(MIGRATION_TIMEOUT).untilAsserted(() -> assertThat(ids)
                .allSatisfy(id -> assertThat(storage().blobOf(id).path()).matches("migrated/[0-9a-f-]{36}")));
        assertThat(ids).allSatisfy(id -> assertThat(new String(objects().read(id), StandardCharsets.UTF_8))
                .startsWith("content-"));
        await().atMost(MIGRATION_TIMEOUT).untilAsserted(() -> assertThat(oldBlobs)
                .noneMatch(blob -> storage().exists(blob)));

        // And : le suivi indique une migration terminée, trois blobs déplacés
        await().atMost(MIGRATION_TIMEOUT).untilAsserted(() -> {
            var migration = rest().storageStatus(name).migration();
            assertThat(migration.mode()).isEqualTo(StorageMigration.FULL);
            assertThat(migration.pending()).isZero();
            assertThat(migration.moved()).isEqualTo(3);
            assertThat(migration.failed()).isZero();
            assertThat(migration.finishedAt()).isNotNull();
        });
    }

    @Test
    default void should_move_a_pending_object_only_once_its_transaction_is_committed() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var transaction = transactions().open(Duration.ofMinutes(10));
        var pending = objects().createIn(transaction.id(), name, "pending.txt", content("pending"));
        var pendingPath = storage().blobOf(pending.id()).path();

        // When : une migration complète est lancée pendant la transaction
        rest().updateStorage(name, new UpdateBucketStorageRequest(null, "after-commit", StorageMigration.FULL));

        // Then : l'objet en attente reste en place tant que la transaction est ouverte
        await().during(Duration.ofSeconds(2))
                .atMost(Duration.ofSeconds(3))
                .until(() -> storage().blobOf(pending.id()).path().equals(pendingPath));

        // When : la transaction est validée ; Then : l'objet est déplacé
        transactions().commit(transaction.id());
        await().atMost(MIGRATION_TIMEOUT)
                .until(() -> storage().blobOf(pending.id()).path().startsWith("after-commit/"));
        assertThat(objects().read(pending.id())).isEqualTo(content("pending"));
    }

    @Test
    default void should_stop_a_full_migration_when_new_blobs_only_is_chosen_later() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        put(name, "x");

        // When : une migration complète est demandée, puis aussitôt remplacée par « nouveaux blobs seulement »
        rest().updateStorage(name, new UpdateBucketStorageRequest("flat", "first", StorageMigration.FULL));
        rest().updateStorage(name, new UpdateBucketStorageRequest("flat", "second", StorageMigration.NEW_BLOBS_ONLY));

        // Then : plus rien n'est en file pour ce bucket
        var migration = rest().storageStatus(name).migration();
        assertThat(migration.mode()).isEqualTo(StorageMigration.NEW_BLOBS_ONLY);
        assertThat(migration.pending()).isZero();
    }

    @Test
    default void should_move_only_the_blobs_that_are_read() {
        // Given : deux objets, et des réglages changés avec migration à l'accès
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var read = put(name, "read");
        var unread = put(name, "unread");
        var unreadPath = storage().blobOf(unread).path();
        rest().updateStorage(name, new UpdateBucketStorageRequest("flat", "on-access", StorageMigration.ON_ACCESS));

        // When : un seul objet est lu ; Then : la lecture sert le contenu, puis ce blob seul est déplacé
        assertThat(objects().read(read)).isEqualTo(content("read"));
        await().atMost(MIGRATION_TIMEOUT)
                .until(() -> storage().blobOf(read).path().startsWith("on-access/"));
        assertThat(objects().read(read)).isEqualTo(content("read"));
        await().during(Duration.ofSeconds(2))
                .atMost(Duration.ofSeconds(3))
                .until(() -> storage().blobOf(unread).path().equals(unreadPath));

        // And : le suivi compte ce déplacement, sans jamais se terminer (les objets jamais lus restent en place)
        var migration = rest().storageStatus(name).migration();
        assertThat(migration.mode()).isEqualTo(StorageMigration.ON_ACCESS);
        assertThat(migration.moved()).isEqualTo(1);
        assertThat(migration.pending()).isZero();
        assertThat(migration.finishedAt()).isNull();
    }

    @Test
    default void should_not_queue_a_read_when_the_bucket_moves_new_blobs_only() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var id = put(name, "kept");
        var path = storage().blobOf(id).path();
        rest().updateStorage(
                        name, new UpdateBucketStorageRequest("flat", "elsewhere", StorageMigration.NEW_BLOBS_ONLY));

        objects().read(id);

        await().during(Duration.ofSeconds(2))
                .atMost(Duration.ofSeconds(3))
                .until(() -> storage().blobOf(id).path().equals(path));
        assertThat(rest().storageStatus(name).migration().pending()).isZero();
    }

    private UUID put(String bucket, String suffix) {
        return objects()
                .create(bucket, suffix + ".txt", "text/plain", content(suffix))
                .id();
    }

    private static byte[] content(String suffix) {
        return ("content-" + suffix).getBytes(StandardCharsets.UTF_8);
    }
}
