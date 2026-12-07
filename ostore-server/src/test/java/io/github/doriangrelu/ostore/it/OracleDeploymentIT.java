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

import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.TransactionStatus;
import io.github.doriangrelu.ostore.infrastructure.config.SchemaNotUpToDateException;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import io.github.doriangrelu.ostore.it.client.OStoreRestClient;
import io.github.doriangrelu.ostore.it.client.ObjectRestClient;
import io.github.doriangrelu.ostore.it.client.TransactionRestClient;
import io.github.doriangrelu.ostore.it.support.ApplicationLauncher;
import io.github.doriangrelu.ostore.it.support.SchemaMigrations;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.Location;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.oracle.OracleContainer;

/**
 * Déploiement Oracle à deux comptes (ADR-0005) : le propriétaire {@code OSTORE_OWNER} porte le schéma, dans les
 * tablespaces {@code OSTORE_DATA} (tables) et {@code OSTORE_IDX} (index), et donne les droits au compte applicatif
 * {@code OSTORE_APP}, qui n'a que {@code CREATE SESSION} : l'application l'utilise pour servir l'API, par synonymes
 * privés, publics ou par {@code CURRENT_SCHEMA}.
 *
 * <p>Chaque scénario repart de comptes neufs ({@code oracle/init-deployment.sql}, en compte privilégié). Le propriétaire
 * migre le schéma au travers de l'application ({@code spring.flyway.user}) ; puis l'application redémarre avec le seul
 * compte applicatif, en validation ({@code ostore.database.migrate=false}), et sert l'API.
 */
class OracleDeploymentIT {

    private static final OracleContainer ORACLE =
            new OracleContainer("gvenzl/oracle-free:23-slim-faststart").withStartupTimeout(Duration.ofMinutes(5));

    private static final String OWNER = "OSTORE_OWNER";

    private static final String OWNER_PASSWORD = "ostore_owner";

    private static final String APP_USER = "OSTORE_APP";

    private static final String APP_PASSWORD = "ostore_app";

    private static final String[] TABLESPACES = {
        "ostore.database.table-tablespace=OSTORE_DATA", "ostore.database.index-tablespace=OSTORE_IDX"
    };

    private static final String[] PRIVATE_SYNONYMS = {
        "ostore.database.oracle.grants=true",
        "ostore.database.oracle.synonyms=true",
        "ostore.database.oracle.schema-owner=" + OWNER,
        "ostore.database.oracle.app-user=" + APP_USER
    };

    private JdbcTemplate system;

    @BeforeAll
    static void startDatabaseServer() {
        ORACLE.start();
    }

    @AfterAll
    static void stopDatabaseServer() {
        ORACLE.stop();
    }

    /** Comptes neufs à chaque scénario, sans synonyme public laissé par le précédent. */
    @BeforeEach
    void createAccounts() {
        var privileged = new DriverManagerDataSource(ORACLE.getJdbcUrl(), "system", ORACLE.getPassword());
        system = new JdbcTemplate(privileged);
        system.queryForList(
                        "SELECT SYNONYM_NAME FROM DBA_SYNONYMS WHERE OWNER = 'PUBLIC' AND TABLE_OWNER = ?",
                        String.class,
                        OWNER)
                .forEach(synonym -> system.execute("DROP PUBLIC SYNONYM " + synonym));
        system.execute("DROP USER IF EXISTS " + APP_USER + " CASCADE");
        system.execute("DROP USER IF EXISTS " + OWNER + " CASCADE");
        new ResourceDatabasePopulator(new ClassPathResource("oracle/init-deployment.sql")).execute(privileged);
    }

    @Test
    void should_place_tables_and_indexes_in_their_tablespaces() {
        // Given : le schéma migré par le propriétaire, tablespaces dédiés
        migrateAsOwner(PRIVATE_SYNONYMS);

        // Then : chaque table OStore est dans OSTORE_DATA, chaque index (PK et UK comprises) dans OSTORE_IDX, comme
        // les éventuels segments LOB ; seule la table d'historique de Flyway reste dans le tablespace par défaut
        var tables = tablespaces(
                "SELECT TABLE_NAME, TABLESPACE_NAME FROM ALL_TABLES WHERE OWNER = ? AND TABLE_NAME <> 'OST_SCHEMA_HISTORY'");
        var indexes = tablespaces("SELECT INDEX_NAME, TABLESPACE_NAME FROM ALL_INDEXES"
                + " WHERE TABLE_OWNER = ? AND TABLE_NAME <> 'OST_SCHEMA_HISTORY'");
        var lobs =
                tablespaces("SELECT TABLE_NAME || '.' || COLUMN_NAME, TABLESPACE_NAME FROM ALL_LOBS WHERE OWNER = ?");

        assertThat(tables).hasSize(9).allSatisfy((table, tablespace) -> assertThat(tablespace)
                .as(table)
                .isEqualTo("OSTORE_DATA"));
        assertThat(indexes)
                .containsKeys("PK_OST_BUCKET", "UK_OST_BUCKET_NAME")
                .allSatisfy(
                        (index, tablespace) -> assertThat(tablespace).as(index).isEqualTo("OSTORE_IDX"));
        assertThat(lobs)
                .allSatisfy((lob, tablespace) -> assertThat(tablespace).as(lob).isEqualTo("OSTORE_DATA"));
    }

    @Test
    void should_serve_the_api_through_private_synonyms() {
        // Given : le schéma migré par le propriétaire, avec les droits et les synonymes privés du compte applicatif
        migrateAsOwner(PRIVATE_SYNONYMS);

        // Then : l'application valide le schéma avec le seul compte applicatif, et sert l'API
        assertApplicationServesTheApi(PRIVATE_SYNONYMS);
    }

    @Test
    void should_serve_the_api_through_public_synonyms() {
        // Given : le schéma migré par le propriétaire, avec les droits et des synonymes publics
        String[] publicSynonyms = {
            "ostore.database.oracle.grants=true",
            "ostore.database.oracle.synonyms=true",
            "ostore.database.oracle.synonym-type=PUBLIC",
            "ostore.database.oracle.schema-owner=" + OWNER,
            "ostore.database.oracle.app-user=" + APP_USER
        };
        migrateAsOwner(publicSynonyms);

        // Then : aucun synonyme privé, l'API est servie par les synonymes publics
        assertThat(system.queryForObject("SELECT COUNT(*) FROM DBA_SYNONYMS WHERE OWNER = ?", Integer.class, APP_USER))
                .isZero();
        assertApplicationServesTheApi(publicSynonyms);
    }

    @Test
    void should_serve_the_api_with_current_schema() {
        // Given : le schéma migré par le propriétaire, avec les droits mais sans synonyme ; le compte applicatif
        // désigne le schéma du propriétaire à chaque connexion
        String[] currentSchema = {
            "ostore.database.oracle.grants=true",
            "ostore.database.oracle.schema-owner=" + OWNER,
            "ostore.database.oracle.app-user=" + APP_USER,
            "spring.datasource.hikari.connection-init-sql=ALTER SESSION SET CURRENT_SCHEMA=" + OWNER
        };
        migrateAsOwner(currentSchema);

        // Then : l'application valide le schéma et sert l'API, sans aucun synonyme
        assertThat(system.queryForObject(
                        "SELECT COUNT(*) FROM DBA_SYNONYMS WHERE TABLE_OWNER = ?", Integer.class, OWNER))
                .isZero();
        assertApplicationServesTheApi(currentSchema);
    }

    @Test
    void should_refuse_to_start_when_grants_and_synonyms_are_not_applied() {
        // Given : le schéma migré par le propriétaire sans les scripts des droits et des synonymes
        SchemaMigrations.migrate(new DriverManagerDataSource(ORACLE.getJdbcUrl(), OWNER, OWNER_PASSWORD));

        // Then : l'application, qui les attend, refuse de démarrer en nommant les scripts en attente
        assertThatThrownBy(() -> start(
                                "ostore.database.migrate=false",
                                "spring.flyway.user=" + OWNER,
                                "spring.flyway.password=" + OWNER_PASSWORD,
                                PRIVATE_SYNONYMS)
                        .close())
                .rootCause()
                .isInstanceOf(SchemaNotUpToDateException.class)
                .hasMessageContaining("R__ostore_grants.sql")
                .hasMessageContaining("R__ostore_synonyms.sql");
    }

    /** Migration par le propriétaire, au travers de l'application, dont la source de données est le compte applicatif. */
    private void migrateAsOwner(String... options) {
        start(
                        "ostore.database.migrate=true",
                        "spring.flyway.user=" + OWNER,
                        "spring.flyway.password=" + OWNER_PASSWORD,
                        options)
                .close();
    }

    /**
     * Démarrage avec le seul compte applicatif, en validation : un bucket, un objet déposé dans une transaction puis
     * engagé, et relu.
     */
    private void assertApplicationServesTheApi(String... options) {
        try (var context = start("ostore.database.migrate=false", null, null, options)) {
            var baseUrl = ApplicationLauncher.baseUrl(context);
            var buckets = new OStoreRestClient(baseUrl);
            var objects = new ObjectRestClient(baseUrl);
            var transactions = new TransactionRestClient(baseUrl);
            var content = "deployed".getBytes(StandardCharsets.UTF_8);

            buckets.create(new CreateBucketRequest("deployed"));
            var transaction = transactions.open(Duration.ofMinutes(5));
            var object = objects.createIn(transaction.id(), "deployed", "note.txt", content);
            var committed = transactions.commit(transaction.id());

            assertThat(committed.status()).isEqualTo(TransactionStatus.COMMITTED);
            assertThat(objects.read(object.id())).isEqualTo(content);

            // And : le helper de test configure Flyway comme l'application, droits et synonymes compris
            var application = context.getBean(Flyway.class).getConfiguration();
            var helper =
                    SchemaMigrations.configure(application.getDataSource(), context.getBean(DatabaseProperties.class));
            assertThat(descriptors(helper.getLocations())).isEqualTo(descriptors(application.getLocations()));
            assertThat(helper.getPlaceholders()).isEqualTo(application.getPlaceholders());
            assertThat(helper.getDefaultSchema()).isEqualTo(application.getDefaultSchema());
        }
    }

    private ConfigurableApplicationContext start(
            String migrate, @Nullable String flywayUser, @Nullable String flywayPassword, String... options) {
        List<String> properties = new ArrayList<>(List.of(TABLESPACES));
        properties.add(migrate);
        if (flywayUser != null) {
            properties.add(flywayUser);
            properties.add(flywayPassword);
        }
        properties.addAll(List.of(options));
        return ApplicationLauncher.start(
                ORACLE.getJdbcUrl(), APP_USER, APP_PASSWORD, properties.toArray(String[]::new));
    }

    private static List<String> descriptors(Location[] locations) {
        return Arrays.stream(locations).map(Location::getDescriptor).toList();
    }

    private Map<String, String> tablespaces(String sql) {
        return system.queryForList(sql, OWNER).stream()
                .collect(Collectors.toMap(
                        row -> String.valueOf(row.values().toArray()[0]),
                        row -> String.valueOf(row.values().toArray()[1])));
    }
}
