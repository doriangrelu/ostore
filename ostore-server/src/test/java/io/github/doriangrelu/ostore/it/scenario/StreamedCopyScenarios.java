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

import io.github.doriangrelu.ostore.contract.dto.CopyObjectRequest;
import io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Copie par le serveur, en flux, quand le driver ne sait pas copier lui-même (ADR-0018 §3) : à exécuter avec un
 * driver sans copie native.
 */
public interface StreamedCopyScenarios extends IntegrationScenario {

    byte[] REPORT = SyntheticContent.slice(9, 0, 4999);

    @Test
    default void should_copy_by_streaming_when_the_driver_cannot_copy_natively() {
        var original = objects().create(newBucket(), "report.csv", "text/csv", REPORT, "owner=finance");

        // When : l'objet est copié dans un autre bucket
        var copy = objects().copy(original.id(), new CopyObjectRequest(newBucket(), null));

        // Then : le serveur a relu et réécrit le contenu, à l'identique
        assertThat(copy.etag()).isEqualTo(original.etag());
        assertThat(copy.size()).isEqualTo(REPORT.length);
        assertThat(copy.metadata()).isEqualTo(Map.of("owner", "finance"));
        assertThat(objects().read(copy.id())).isEqualTo(REPORT);
    }
}
