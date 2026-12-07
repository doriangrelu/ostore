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
package io.github.doriangrelu.ostore.infrastructure.properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.Oracle;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.SynonymType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/**
 * Noms injectés dans le DDL Oracle (tablespaces, propriétaire, compte applicatif) refusés au démarrage s'ils ne sont
 * pas des identifiants SQL simples, et placeholders Flyway construits en un seul endroit (ADR-0005).
 */
class DatabasePropertiesTest {

    @Test
    void should_refuse_grants_without_owner_and_app_user() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Oracle(true, false, null, "OSTORE_APP", SynonymType.PRIVATE))
                .withMessageContaining("ostore.database.oracle.schema-owner");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Oracle(false, true, "OSTORE_OWNER", " ", SynonymType.PRIVATE))
                .withMessageContaining("ostore.database.oracle.app-user");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ostore owner", "\"X\"", "a;b"})
    void should_refuse_an_owner_that_is_not_an_identifier(String owner) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Oracle(true, true, owner, "OSTORE_APP", SynonymType.PRIVATE))
                .withMessageContaining("ostore.database.oracle.schema-owner");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Oracle(true, true, "OSTORE_OWNER", owner, SynonymType.PRIVATE))
                .withMessageContaining("ostore.database.oracle.app-user");
    }

    @Test
    void should_build_the_placeholders_of_private_synonyms() {
        var database = new DatabaseProperties(
                "OSTORE_DATA", null, true, new Oracle(true, true, "OSTORE_OWNER", "OSTORE_APP", null));

        assertThat(database.flywayPlaceholders())
                .containsEntry("ostore_table_tablespace_clause", "TABLESPACE OSTORE_DATA")
                .containsEntry("ostore_index_tablespace_clause", "")
                .containsEntry("ostore_schema_owner", "OSTORE_OWNER")
                .containsEntry("ostore_app_user", "OSTORE_APP")
                .containsEntry("ostore_synonym_type", "")
                .containsEntry("ostore_synonym_prefix", "OSTORE_APP.");
        assertThat(database.optionalOracleLocations())
                .containsExactly("classpath:db/optional/oracle/grants", "classpath:db/optional/oracle/synonyms");
    }

    @Test
    void should_build_the_placeholders_of_public_synonyms() {
        var database = new DatabaseProperties(
                null, null, true, new Oracle(false, true, "OSTORE_OWNER", "OSTORE_APP", SynonymType.PUBLIC));

        assertThat(database.flywayPlaceholders())
                .containsEntry("ostore_synonym_type", "PUBLIC")
                .containsEntry("ostore_synonym_prefix", "");
        assertThat(database.optionalOracleLocations()).containsExactly("classpath:db/optional/oracle/synonyms");
    }

    @Test
    void should_add_nothing_without_grants_nor_synonyms() {
        var database = new DatabaseProperties(null, null, true, null);

        assertThat(database.flywayPlaceholders())
                .containsOnlyKeys("ostore_table_tablespace_clause", "ostore_index_tablespace_clause");
        assertThat(database.optionalOracleLocations()).isEmpty();
    }

    @Test
    void should_name_the_history_table_in_the_native_case() {
        assertThat(DatabaseProperties.flywayHistoryTable(true)).isEqualTo("OST_SCHEMA_HISTORY");
        assertThat(DatabaseProperties.flywayHistoryTable(false)).isEqualTo("ost_schema_history");
    }

    @Test
    void should_give_the_owner_schema_to_flyway_on_oracle() {
        var owner = new DatabaseProperties(
                null, null, true, new Oracle(true, false, "ostore_owner", "OSTORE_APP", SynonymType.PRIVATE));

        assertThat(owner.oracleFlywaySchema()).contains("OSTORE_OWNER");
        assertThat(new DatabaseProperties(null, null, true, null).oracleFlywaySchema())
                .isEmpty();
    }

    @Test
    void should_locate_the_migrations_of_a_vendor() {
        assertThat(DatabaseProperties.migrationLocation("oracle")).isEqualTo("classpath:db/migration/oracle");
        assertThat(DatabaseProperties.migrationLocation("postgresql")).isEqualTo("classpath:db/migration/postgresql");
    }

    @Test
    void should_configure_flyway_with_the_same_migration_location() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));

        assertThat(yaml.getObject()).containsEntry("spring.flyway.locations", DatabaseProperties.MIGRATION_LOCATION);
    }
}
