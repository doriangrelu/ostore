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
import static org.awaitility.Awaitility.await;

import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Délai de grâce de la purge (ADR-0006, révision du 2026-11-30), réglé à {@value #GRACE_SECONDS} s. */
public interface GraceDelayScenarios extends IntegrationScenario {

    int GRACE_SECONDS = 3;
    byte[] V1 = "version 1".getBytes(UTF_8);
    byte[] V2 = "version 2".getBytes(UTF_8);

    @Test
    default void should_keep_a_replaced_blob_readable_during_the_grace_delay() {
        var document = objects().create(newBucket(), "report.csv", "text/csv", V1);
        var previous = storage().blobOf(document.id());

        // When : le contenu est remplacé
        objects().replace(document.id(), "text/csv", V2);

        // Then : l'ancien blob reste là pendant le délai de grâce (un lecteur en cours le lit jusqu'au bout), puis il
        // est purgé
        await().during(Duration.ofSeconds(1))
                .atMost(Duration.ofSeconds(GRACE_SECONDS))
                .until(() -> storage().exists(previous));
        await().atMost(Duration.ofSeconds(15)).until(() -> !storage().exists(previous));
    }
}
