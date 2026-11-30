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

import static io.github.doriangrelu.ostore.it.support.IntegrationScenario.problemOf;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.contract.dto.CopyObjectRequest;
import io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Limites d'un objet (ADR-0018), avec une taille maximale abaissée à {@value #LIMIT} octets : un dépôt, un
 * remplacement ou une copie trop gros est refusé avant d'écrire, et le type de contenu est borné par sa colonne.
 */
public interface ObjectLimitScenarios extends IntegrationScenario {

    int LIMIT = 1024;
    byte[] AT_LIMIT = SyntheticContent.slice(3, 0, LIMIT - 1);
    byte[] OVER_LIMIT = SyntheticContent.slice(4, 0, LIMIT);

    /**
     * Objet déposé avant que la limite ne baisse : seules ses métadonnées sont enregistrées, sans blob, ce qui
     * prouve qu'une copie refusée ne lit pas son contenu.
     */
    UUID objectStoredBeforeTheLimit(String bucket, long size);

    @Test
    default void should_refuse_an_object_over_the_size_limit() {
        var bucket = newBucket();

        // Then : un dépôt au-delà de la limite est refusé, un dépôt à la limite accepté
        assertThat(problemOf(() -> objects().create(bucket, "big.bin", "application/octet-stream", OVER_LIMIT)))
                .extracting(Problem::status, Problem::code)
                .containsExactly(413, "OBJECT_TOO_LARGE");
        var stored = objects().create(bucket, "fits.bin", "application/octet-stream", AT_LIMIT);

        // And : son remplacement par un contenu trop gros est refusé, le contenu reste intact
        assertThat(problemOf(() -> objects().replace(stored.id(), "application/octet-stream", OVER_LIMIT))
                        .code())
                .isEqualTo("OBJECT_TOO_LARGE");
        assertThat(objects().read(stored.id())).isEqualTo(AT_LIMIT);

        // And : un objet déposé avant que la limite ne baisse ne peut plus être copié
        var legacy = objectStoredBeforeTheLimit(bucket, LIMIT + 1L);
        assertThat(problemOf(() -> objects().copy(legacy, new CopyObjectRequest(null, null)))
                        .code())
                .isEqualTo("OBJECT_TOO_LARGE");
    }

    @Test
    default void should_refuse_a_content_type_longer_than_its_column() {
        var longest = "application/" + "x".repeat(255 - "application/".length());
        var tooLong = longest + "x";

        // Then : 255 caractères sont acceptés, un de plus est refusé au dépôt comme au remplacement
        var stored = objects().create(newBucket(), "odd.bin", longest, AT_LIMIT);
        assertThat(stored.contentType()).isEqualTo(longest);
        assertThat(problemOf(() -> objects().create(newBucket(), "odd.bin", tooLong, AT_LIMIT)))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "INVALID_CONTENT_TYPE");
        assertThat(problemOf(() -> objects().replace(stored.id(), tooLong, AT_LIMIT))
                        .code())
                .isEqualTo("INVALID_CONTENT_TYPE");
    }
}
