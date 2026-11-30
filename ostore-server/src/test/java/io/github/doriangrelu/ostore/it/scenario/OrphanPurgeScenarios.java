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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Purge des blobs orphelins (ADR-0006, révision du 2026-11-30), avec un délai des orphelins de
 * {@value #ORPHAN_SECONDS} s.
 */
public interface OrphanPurgeScenarios extends IntegrationScenario {

    int ORPHAN_SECONDS = 3;

    /**
     * Dépôt dont le blob est écrit mais dont la transaction SQL n'aboutit jamais, comme si le serveur s'arrêtait
     * entre les deux.
     *
     * @return emplacement du blob écrit
     */
    BlobLocation storeThenStopBeforeCommit(String bucket, byte[] content);

    @Test
    default void should_purge_the_blob_of_an_upload_interrupted_before_its_commit() {
        // Given : un dépôt interrompu après l'écriture de son blob, avant l'enregistrement de l'objet
        var orphan = storeThenStopBeforeCommit(newBucket(), "orphan".getBytes(UTF_8));
        assertThat(storage().exists(orphan)).isTrue();

        // Then : l'intention de purge enregistrée avant l'écriture fait disparaître l'orphelin à son échéance
        await().atMost(Duration.ofSeconds(15)).until(() -> !storage().exists(orphan));
    }
}
