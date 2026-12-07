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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.infrastructure.config.SchemaNotUpToDateException;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import io.github.doriangrelu.ostore.it.client.OStoreRestClient;
import io.github.doriangrelu.ostore.it.support.ApplicationLauncher;
import io.github.doriangrelu.ostore.it.support.SchemaMigrations;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.Location;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Schéma appliqué à part ({@code ostore.database.migrate=false}, ADR-0005) : l'application valide le schéma sans le
 * migrer, démarre s'il est à jour et refuse de démarrer sinon, en disant ce qui manque.
 *
 * <p>Chaque scénario a sa propre base, préparée par Flyway seul ({@link SchemaMigrations}), puis démarre sa propre
 * application ({@link ApplicationLauncher}).
 */
class SchemaValidationPostgresIT {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    private static final AtomicInteger DATABASES = new AtomicInteger();

    private String jdbcUrl;

    private DriverManagerDataSource dataSource;

    @BeforeAll
    static void startDatabaseServer() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabaseServer() {
        POSTGRES.stop();
    }

    @BeforeEach
    void createEmptyDatabase() {
        var name = "ostore_" + DATABASES.incrementAndGet();
        new JdbcTemplate(dataSource(POSTGRES.getJdbcUrl())).execute("CREATE DATABASE " + name);
        jdbcUrl = "jdbc:postgresql://%s:%d/%s".formatted(POSTGRES.getHost(), POSTGRES.getFirstMappedPort(), name);
        dataSource = dataSource(jdbcUrl);
    }

    @Test
    void should_start_on_an_up_to_date_schema() {
        // Given : un schéma appliqué à part, à jour
        SchemaMigrations.migrate(dataSource);

        // When : l'application démarre sans migrer
        try (var context = startWithoutMigrating()) {

            // Then : elle sert l'API
            var listed = new OStoreRestClient(ApplicationLauncher.baseUrl(context))
                    .exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);
            assertThat(listed.getStatusCode().value()).isEqualTo(200);
        }
    }

    @Test
    void should_prepare_the_database_as_the_application_configures_flyway() {
        // Given : l'application démarrée sur un schéma préparé par le helper de test
        SchemaMigrations.migrate(dataSource);

        try (var context = startWithoutMigrating()) {
            // Then : le helper configure Flyway comme l'application (locations, placeholders, table d'historique),
            // pour qu'une évolution de l'une ne laisse pas l'autre derrière
            var application = context.getBean(Flyway.class).getConfiguration();
            var helper = SchemaMigrations.configure(dataSource, context.getBean(DatabaseProperties.class));

            assertThat(descriptors(helper.getLocations())).isEqualTo(descriptors(application.getLocations()));
            assertThat(helper.getPlaceholders()).isEqualTo(application.getPlaceholders());
            assertThat(helper.getTable()).isEqualTo(application.getTable());
            assertThat(helper.getDefaultSchema()).isEqualTo(application.getDefaultSchema());
        }
    }

    @Test
    void should_refuse_oracle_grants_and_synonyms_on_postgresql() {
        // Then : droits et synonymes Oracle demandés sur PostgreSQL, l'application refuse de démarrer
        assertThatThrownBy(() -> ApplicationLauncher.start(
                                jdbcUrl,
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword(),
                                "ostore.database.oracle.grants=true",
                                "ostore.database.oracle.schema-owner=OSTORE_OWNER",
                                "ostore.database.oracle.app-user=OSTORE_APP")
                        .close())
                .rootCause()
                .hasMessageContaining("apply to Oracle only");
    }

    @Test
    void should_start_on_a_schema_ahead_of_the_application() {
        // Given : un schéma à jour, puis une migration d'une version plus récente de l'application (retour arrière
        // du jar, montée de version progressive)
        SchemaMigrations.migrate(dataSource);
        new JdbcTemplate(dataSource).update("""
                INSERT INTO ost_schema_history (installed_rank, version, description, type, script, checksum,
                    installed_by, execution_time, success)
                SELECT MAX(installed_rank) + 1, '9.9.9.001', 'future tables', 'SQL', 'V9_9_9_001__future_tables.sql',
                    1, current_user, 0, TRUE
                FROM ost_schema_history
                """);

        // When : l'application démarre sans migrer
        try (var context = startWithoutMigrating()) {

            // Then : elle tolère le schéma plus récent et sert l'API
            var listed = new OStoreRestClient(ApplicationLauncher.baseUrl(context))
                    .exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);
            assertThat(listed.getStatusCode().value()).isEqualTo(200);
        }
    }

    @Test
    void should_refuse_to_start_on_a_schema_behind() {
        // Given : un schéma resté à une version antérieure
        SchemaMigrations.migrate(dataSource, "1.7.0.006");

        // Then : l'application refuse de démarrer, en disant la version attendue, la trouvée et ce qui manque
        assertThatThrownBy(this::startWithoutMigrating)
                .rootCause()
                .isInstanceOf(SchemaNotUpToDateException.class)
                .hasMessageContaining("expected version 1.8.0.006")
                .hasMessageContaining("found 1.7.0.006")
                .hasMessageContaining("V1_8_0_001__upload_tables.sql");
    }

    @Test
    void should_refuse_to_start_on_an_empty_schema() {
        // Then : sur une base vide, l'application refuse de démarrer
        assertThatThrownBy(this::startWithoutMigrating)
                .rootCause()
                .isInstanceOf(SchemaNotUpToDateException.class)
                .hasMessageContaining("found none");

        // And : elle n'a rien créé, pas même la table d'historique
        var historyTable = new JdbcTemplate(dataSource)
                .queryForObject("SELECT to_regclass('public.ost_schema_history')::text", String.class);
        assertThat(historyTable).isNull();
    }

    @Test
    void should_refuse_to_start_on_a_divergent_checksum() {
        // Given : un schéma à jour, dont l'historique d'un script ne correspond plus au script embarqué
        SchemaMigrations.migrate(dataSource);
        new JdbcTemplate(dataSource).update("UPDATE ost_schema_history SET checksum = 0 WHERE version = '1.0.0.001'");

        // Then : l'application refuse de démarrer, nomme le script divergent et donne le diagnostic de Flyway
        assertThatThrownBy(this::startWithoutMigrating)
                .rootCause()
                .isInstanceOf(SchemaNotUpToDateException.class)
                .hasMessageContaining("V1_0_0_001__bucket_tables.sql")
                .hasMessageContaining("checksum mismatch");
    }

    private ConfigurableApplicationContext startWithoutMigrating() {
        return ApplicationLauncher.start(
                jdbcUrl, POSTGRES.getUsername(), POSTGRES.getPassword(), "ostore.database.migrate=false");
    }

    private static List<String> descriptors(Location[] locations) {
        return Arrays.stream(locations).map(Location::getDescriptor).toList();
    }

    private static DriverManagerDataSource dataSource(String url) {
        return new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
