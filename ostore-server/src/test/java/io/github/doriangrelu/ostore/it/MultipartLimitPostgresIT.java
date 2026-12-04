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
package io.github.doriangrelu.ostore.it;

import static io.github.doriangrelu.ostore.it.support.IntegrationScenario.problemOf;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.InputStreamResource;
import org.springframework.test.context.TestPropertySource;

/**
 * Taille maximale d'un objet envoyé en plusieurs parties (ADR-0018), abaissée à 20 Mio : la somme des parties reçues
 * est bornée, et une partie qui la ferait dépasser est refusée avant d'être écrite.
 */
@TestPropertySource(properties = "ostore.limits.max-object-size=20MB")
class MultipartLimitPostgresIT extends PostgresIntegrationTest {

    private static final long LIMIT = 20L * 1024 * 1024;

    @Test
    void should_refuse_a_part_that_would_exceed_the_maximum_size() {
        var upload = uploads().start(newBucket(), new StartUploadRequest(null, null, null));
        var id = upload.uploadId();

        // Given : une première partie qui laisse 100 octets sous la limite
        var first =
                uploads().putPart(id, 1, LIMIT - 100, new InputStreamResource(SyntheticContent.stream(LIMIT - 100, 5)));

        // Then : une partie qui ferait dépasser la limite est refusée avant d'être écrite
        assertThat(problemOf(() -> uploads().putPart(id, 2, new byte[101])))
                .extracting(Problem::status, Problem::code)
                .containsExactly(413, "OBJECT_TOO_LARGE");
        assertThat(uploads().get(id).parts()).hasSize(1);

        // And : une partie qui tient est acceptée, et la première peut être renvoyée (elle se remplace)
        var last = uploads().putPart(id, 2, new byte[100]);
        var again =
                uploads().putPart(id, 1, LIMIT - 100, new InputStreamResource(SyntheticContent.stream(LIMIT - 100, 5)));
        assertThat(again.etag()).isEqualTo(first.etag());

        // When : l'envoi est finalisé, l'objet atteint exactement la limite
        assertThat(uploads().complete(id, again, last).size()).isEqualTo(LIMIT);
    }
}
