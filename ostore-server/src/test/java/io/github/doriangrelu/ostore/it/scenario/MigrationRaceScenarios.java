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
import io.github.doriangrelu.ostore.it.support.WriteGate;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Migration d'un blob concurrente d'une écriture (ADR-0019 §3), avec le driver {@code gated} : la copie du blob
 * attend au portillon pendant que l'objet change. L'objet l'emporte, la copie est abandonnée et purgée.
 */
public interface MigrationRaceScenarios extends IntegrationScenario {

    /** Racine du driver {@code gated} dans les TI. */
    Path ROOT = Path.of("target/it-storage");

    @AfterEach
    default void openTheMigrationGate() {
        WriteGate.open();
    }

    @Test
    default void should_drop_the_copy_of_an_object_deleted_during_its_migration() throws IOException {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var id = objects()
                .create(name, "race.txt", "text/plain", "race".getBytes(StandardCharsets.UTF_8))
                .id();
        var location = "race-" + UUID.randomUUID();

        // Given : la copie de la migration est retenue au portillon
        WriteGate.close();
        rest().updateStorage(name, new UpdateBucketStorageRequest(null, location, StorageMigration.FULL));
        WriteGate.awaitArrivals(1);

        // When : l'objet est supprimé pendant la copie, puis la copie repart
        objects().delete(id);
        WriteGate.open();

        // Then : la migration s'achève sans rien déplacer, et la copie orpheline est purgée
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            var migration = rest().storageStatus(name).migration();
            assertThat(migration.pending()).isZero();
            assertThat(migration.moved()).isZero();
        });
        await().atMost(Duration.ofSeconds(30)).until(() -> filesUnder(ROOT.resolve(location)) == 0);
    }

    @Test
    default void should_follow_a_second_full_migration_requested_during_a_copy() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var id = objects()
                .create(name, "twice.txt", "text/plain", "twice".getBytes(StandardCharsets.UTF_8))
                .id();

        // Given : la copie vers un premier emplacement est retenue au portillon
        WriteGate.close();
        rest().updateStorage(name, new UpdateBucketStorageRequest(null, "first", StorageMigration.FULL));
        WriteGate.awaitArrivals(1);

        // When : une seconde migration complète est demandée, puis la première copie repart
        rest().updateStorage(name, new UpdateBucketStorageRequest(null, "second", StorageMigration.FULL));
        WriteGate.open();

        // Then : l'objet finit au second emplacement, et la migration se termine
        await().atMost(Duration.ofSeconds(30))
                .until(() -> storage().blobOf(id).path().startsWith("second/"));
        await().atMost(Duration.ofSeconds(30))
                .until(() -> rest().storageStatus(name).migration().finishedAt() != null);
        assertThat(new String(objects().read(id), StandardCharsets.UTF_8)).isEqualTo("twice");
    }

    private static long filesUnder(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return 0;
        }
        try (var files = Files.walk(directory)) {
            return files.filter(Files::isRegularFile).count();
        }
    }
}
