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
package io.github.doriangrelu.ostore.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Message du refus de démarrer sur un schéma appliqué à part qui n'est pas à jour (ADR-0005). */
class SchemaNotUpToDateExceptionTest {

    @Test
    void should_list_the_pending_or_divergent_scripts() {
        var exception = new SchemaNotUpToDateException(
                "1.8.0.006", "1.7.0.006", List.of("V1_8_0_001__upload_tables.sql", "R__ostore_grants.sql"), null);

        assertThat(exception)
                .hasMessageStartingWith(
                        "Database schema is not up to date: expected version 1.8.0.006, found 1.7.0.006;"
                                + " pending or divergent: V1_8_0_001__upload_tables.sql, R__ostore_grants.sql.");
    }

    @Test
    void should_omit_the_script_list_on_a_general_error() {
        var exception = new SchemaNotUpToDateException(
                "1.8.0.006", "1.8.0.006", List.of(), "Unable to read the schema history table");

        assertThat(exception)
                .hasMessageNotContaining("pending or divergent")
                .hasMessageStartingWith(
                        "Database schema is not up to date: expected version 1.8.0.006, found 1.8.0.006.")
                .hasMessageEndingWith(" Flyway: Unable to read the schema history table");
    }
}
