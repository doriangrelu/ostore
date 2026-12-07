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

import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.Oracle;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.SynonymType;
import io.github.doriangrelu.ostore.it.client.OStoreRestClient;
import io.github.doriangrelu.ostore.it.scenario.RenderedSqlScenarios;
import io.github.doriangrelu.ostore.it.support.ApplicationLauncher;
import io.github.doriangrelu.ostore.it.support.RenderedSql;
import io.github.doriangrelu.ostore.it.support.SchemaMigrations;
import io.github.doriangrelu.ostore.it.support.TestDatabase;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.oracle.OracleContainer;

/**
 * SQL rendu sur Oracle : un compte propriétaire par appel à {@link #emptyDatabase()}, tablespaces dédiés
 * ({@code OSTORE_DATA}, {@code OSTORE_IDX}) ; et, propres à Oracle, les droits et synonymes du compte applicatif
 * ({@code OSTORE_OWNER}, {@code OSTORE_APP}, {@code oracle/init-deployment.sql}), rendus puis appliqués par le
 * propriétaire.
 */
class RenderedSqlOracleIT implements RenderedSqlScenarios {

    private static final OracleContainer ORACLE =
            new OracleContainer("gvenzl/oracle-free:23-slim-faststart").withStartupTimeout(Duration.ofMinutes(5));

    private static final AtomicInteger ACCOUNTS = new AtomicInteger();

    private static final String OWNER = "OSTORE_OWNER";

    private static final String APP_USER = "OSTORE_APP";

    private static final String[] TABLESPACES = {"--table-tablespace", "OSTORE_DATA", "--index-tablespace", "OSTORE_IDX"
    };

    private static final String[] TWO_ACCOUNTS = {
        "--grants", "--synonyms", "--schema-owner", OWNER, "--app-user", APP_USER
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

    /** Tablespaces, et propriétaire et compte applicatif neufs, sans synonyme public laissé par un autre scénario. */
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
    void should_render_grants_and_synonyms() {
        // Given : le SQL complet rendu avec les droits et les synonymes privés du compte applicatif
        var sql = RenderedSql.render(arguments(TWO_ACCOUNTS));

        // When : le propriétaire l'applique
        var owner = owner();
        RenderedSql.apply(owner, sql);

        // Then : l'application valide le schéma avec le seul compte applicatif, et sert l'API
        var properties = applicationProperties(SynonymType.PRIVATE);
        try (var context = ApplicationLauncher.start(
                ORACLE.getJdbcUrl(), APP_USER, "ostore_app", properties.toArray(String[]::new))) {
            var created = new OStoreRestClient(ApplicationLauncher.baseUrl(context))
                    .create(new CreateBucketRequest("rendered"));
            assertThat(created.name()).isEqualTo("rendered");
        }

        // And : migrée par le propriétaire, l'application n'applique rien de plus
        var history = "SELECT COUNT(*) FROM OST_SCHEMA_HISTORY";
        Integer before = owner.jdbc().queryForObject(history, Integer.class);
        var migrating = Stream.concat(
                        properties.stream().filter(property -> !property.startsWith("ostore.database.migrate")),
                        Stream.of(
                                "ostore.database.migrate=true",
                                "spring.flyway.user=" + OWNER,
                                "spring.flyway.password=" + owner.password()))
                .toArray(String[]::new);
        ApplicationLauncher.start(ORACLE.getJdbcUrl(), APP_USER, "ostore_app", migrating)
                .close();
        assertThat(owner.jdbc().queryForObject(history, Integer.class)).isEqualTo(before);
    }

    @Test
    void should_replace_the_repeatable_history_row_on_re_render() {
        // Given : le schéma rendu et appliqué avec des synonymes privés
        var owner = owner();
        RenderedSql.apply(owner, RenderedSql.render(arguments(TWO_ACCOUNTS)));
        var publicSynonyms = deployment(SynonymType.PUBLIC);

        // When : seuls les répétables sont rendus de nouveau, en synonymes publics, et appliqués
        var latest = latestVersion(owner, publicSynonyms);
        RenderedSql.apply(owner, RenderedSql.render(arguments(TWO_ACCOUNTS, new String[] {
            "--synonym-type", "PUBLIC", "--from", latest
        })));

        // Then : une seule ligne d'historique par répétable, les synonymes publics existent, et Flyway valide
        assertThat(owner.jdbc()
                        .queryForList(
                                "SELECT \"script\" FROM OST_SCHEMA_HISTORY WHERE \"version\" IS NULL ORDER BY 1",
                                String.class))
                .containsExactly("R__ostore_grants.sql", "R__ostore_synonyms.sql");
        assertThat(system.queryForObject(
                        "SELECT COUNT(*) FROM DBA_SYNONYMS WHERE OWNER = 'PUBLIC' AND TABLE_OWNER = ?",
                        Integer.class,
                        OWNER))
                .isEqualTo(10);
        var validation = SchemaMigrations.configure(owner.dataSource(), publicSynonyms)
                .load()
                .validateWithResult();
        assertThat(validation.validationSuccessful)
                .as(String.valueOf(validation.invalidMigrations))
                .isTrue();
    }

    @Override
    public TestDatabase emptyDatabase() {
        var account = "OSTORE_RENDERED_" + ACCOUNTS.incrementAndGet();
        system.execute("CREATE USER " + account + " IDENTIFIED BY \"rendered\" DEFAULT TABLESPACE USERS"
                + " QUOTA UNLIMITED ON USERS QUOTA UNLIMITED ON OSTORE_DATA QUOTA UNLIMITED ON OSTORE_IDX");
        system.execute("GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE TO " + account);
        return new TestDatabase(ORACLE.getJdbcUrl(), account, "rendered");
    }

    @Override
    public DatabaseProperties deployment() {
        return new DatabaseProperties("OSTORE_DATA", "OSTORE_IDX", true, null);
    }

    @Override
    public List<String> renderArguments() {
        return Arrays.asList(arguments());
    }

    @Override
    public List<String> applicationProperties() {
        return List.of("ostore.database.table-tablespace=OSTORE_DATA", "ostore.database.index-tablespace=OSTORE_IDX");
    }

    @Override
    public List<String> catalogQueries() {
        return List.of(
                "SELECT TABLE_NAME, CONSTRAINT_NAME, CONSTRAINT_TYPE, SEARCH_CONDITION_VC, R_CONSTRAINT_NAME,"
                        + " DELETE_RULE FROM USER_CONSTRAINTS WHERE GENERATED = 'USER NAME'"
                        + " AND TABLE_NAME NOT LIKE 'BIN$%'",
                "SELECT TABLE_NAME, TABLESPACE_NAME FROM USER_TABLES",
                "SELECT INDEX_NAME, TABLE_NAME, TABLESPACE_NAME, UNIQUENESS FROM USER_INDEXES WHERE GENERATED = 'N'",
                "SELECT TABLE_NAME, COLUMN_NAME, GENERATION_TYPE FROM USER_TAB_IDENTITY_COLS");
    }

    @Override
    public String historyTable() {
        return "OST_SCHEMA_HISTORY";
    }

    private static TestDatabase owner() {
        return new TestDatabase(ORACLE.getJdbcUrl(), OWNER, "ostore_owner");
    }

    /** Arguments du rendu : Oracle, tablespaces dédiés, puis les options données. */
    private static String[] arguments(String[]... options) {
        var vendor = Stream.of("--vendor", "oracle");
        var all = Stream.concat(Stream.of(TABLESPACES), Stream.of(options).flatMap(Stream::of));
        return Stream.concat(vendor, all).toArray(String[]::new);
    }

    private static DatabaseProperties deployment(SynonymType synonymType) {
        return new DatabaseProperties(
                "OSTORE_DATA", "OSTORE_IDX", true, new Oracle(true, true, OWNER, APP_USER, synonymType));
    }

    private static List<String> applicationProperties(SynonymType synonymType) {
        return List.of(
                "ostore.database.migrate=false",
                "ostore.database.table-tablespace=OSTORE_DATA",
                "ostore.database.index-tablespace=OSTORE_IDX",
                "ostore.database.oracle.grants=true",
                "ostore.database.oracle.synonyms=true",
                "ostore.database.oracle.synonym-type=" + synonymType,
                "ostore.database.oracle.schema-owner=" + OWNER,
                "ostore.database.oracle.app-user=" + APP_USER);
    }

    /** Dernière version appliquée au schéma, telle que Flyway la lit. */
    private static String latestVersion(TestDatabase database, DatabaseProperties deployment) {
        return Stream.of(SchemaMigrations.configure(database.dataSource(), deployment)
                        .load()
                        .info()
                        .applied())
                .map(MigrationInfo::getVersion)
                .filter(version -> version != null)
                .reduce((first, second) -> second)
                .orElseThrow()
                .toString();
    }
}
