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
package io.github.doriangrelu.ostore.infrastructure.migration.render;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Chemin d'un script relatif à sa location (colonne {@code script} de l'historique), tiré de l'URL de la ressource :
 * fichier dans les TI, entrée du jar exécutable de Spring Boot ({@code jar:nested:…}) en production.
 */
class MigrationScriptsTest {

    @ParameterizedTest
    @CsvSource({
        "file:/work/ostore-server/target/classes/db/migration/oracle/V1_0_0_001__bucket_tables.sql,"
                + " V1_0_0_001__bucket_tables.sql",
        "jar:nested:/app/ostore-server.jar/!BOOT-INF/classes/!/db/migration/oracle/V1_0_0_001__bucket_tables.sql,"
                + " V1_0_0_001__bucket_tables.sql",
        "jar:nested:/opt/db/migration/oracle/ostore.jar/!BOOT-INF/classes/!/db/migration/oracle/V1_8_0_001__x.sql,"
                + " V1_8_0_001__x.sql",
        "jar:nested:/app/ostore-server.jar/!BOOT-INF/classes/!/db/migration/oracle/sub/V2_0__in_a_folder.sql,"
                + " sub/V2_0__in_a_folder.sql"
    })
    void should_give_the_path_relative_to_the_location(String url, String expected) {
        assertThat(MigrationScripts.relativePath("db/migration/oracle", url)).isEqualTo(expected);
    }
}
