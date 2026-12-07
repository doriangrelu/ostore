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

import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.Oracle;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.SynonymType;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.migration.JavaMigration;
import org.flywaydb.core.api.resolver.ResolvedMigration;
import org.flywaydb.core.internal.database.DatabaseType;
import org.flywaydb.core.internal.database.DatabaseTypeRegister;
import org.flywaydb.core.internal.parser.ParsingContext;
import org.flywaydb.core.internal.resolver.sql.SqlMigrationResolver;
import org.flywaydb.core.internal.scanner.Scanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Commande {@code render-sql} (ADR-0005) : arguments, choix des scripts selon les versions, placeholders, et sommes de
 * contrôle identiques à celles de Flyway. L'application du SQL rendu sur une vraie base est prouvée par les TI
 * {@code RenderedSql*IT}.
 */
class RenderSqlCommandTest {

    private static final Pattern SCRIPT_HEADER = Pattern.compile("(?m)^-- .+ ([VR]\\w*__\\w+\\.sql)$");

    private static final Pattern HISTORY_ROW = Pattern.compile("'([VR]\\w*__\\w+\\.sql)', (-?\\d+),");

    @Test
    void should_print_help_and_fail_without_vendor() {
        var rendered = render();

        assertThat(rendered.exitCode()).isEqualTo(2);
        assertThat(rendered.err()).contains("--vendor");
        assertThat(rendered.out()).isEmpty();
    }

    @Test
    void should_print_help_on_request() {
        var rendered = render("--help");

        assertThat(rendered.exitCode()).isZero();
        assertThat(rendered.out()).contains("--vendor", "--from", "--to", "--output");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "--vendor mysql",
                "--vendor oracle --table-tablespace a;b",
                "--vendor oracle --index-tablespace \"X\"",
                "--vendor oracle --grants",
                "--vendor postgresql --grants --schema-owner OSTORE_OWNER --app-user OSTORE_APP",
                "--vendor oracle --synonym-type SOMETIMES",
                "--vendor postgresql --from not-a-version",
                "--vendor postgresql --unknown",
                "--vendor"
            })
    void should_refuse_an_invalid_argument(String arguments) {
        var rendered = render(arguments.split(" "));

        assertThat(rendered.exitCode()).isEqualTo(2);
        assertThat(rendered.err()).contains("--vendor");
        assertThat(rendered.out()).isEmpty();
    }

    @Test
    void should_refuse_an_invalid_tablespace() {
        var rendered = render("--vendor", "oracle", "--table-tablespace", "a;b");

        assertThat(rendered.exitCode()).isEqualTo(2);
        assertThat(rendered.err()).contains("a;b");
    }

    @Test
    void should_render_every_script_in_flyway_order() {
        var rendered = render("--vendor", "postgresql");

        assertThat(rendered.exitCode()).isZero();
        assertThat(firstStatement(rendered.out())).startsWith("CREATE TABLE \"ost_schema_history\"");
        var scripts = scripts(rendered.out());
        assertThat(scripts)
                .hasSize(40)
                .startsWith("V1_0_0_001__bucket_tables.sql", "V1_0_0_002__bucket_indexes.sql")
                .endsWith("V1_8_0_006__upload_comments.sql")
                .isSorted();
        assertThat(historyRows(rendered.out()).keySet()).containsExactlyElementsOf(scripts);
        assertThat(rendered.out().indexOf("-- 1.0.0.002 V1_0_0_002__bucket_indexes.sql"))
                .isGreaterThan(rendered.out().indexOf("'V1_0_0_001__bucket_tables.sql'"));
    }

    @Test
    void should_name_each_script_by_its_version_or_its_description() {
        var rendered =
                render("--vendor", "oracle", "--grants", "--schema-owner", "OSTORE_OWNER", "--app-user", "OSTORE_APP");

        assertThat(rendered.out())
                .contains("\n-- 1.0.0.001 V1_0_0_001__bucket_tables.sql\n")
                .contains("\n-- 1.8.0.006 V1_8_0_006__upload_comments.sql\n")
                .contains("\n-- ostore grants R__ostore_grants.sql\n");
    }

    @Test
    void should_stop_oracle_at_the_first_error_and_commit_then_exit_at_the_end() {
        var rendered = render("--vendor", "oracle");

        var lines = rendered.out().lines().filter(line -> !line.isBlank()).toList();
        assertThat(firstStatement(rendered.out())).isEqualTo("WHENEVER SQLERROR EXIT FAILURE ROLLBACK");
        assertThat(lines)
                .containsSubsequence(
                        "WHENEVER SQLERROR EXIT FAILURE ROLLBACK",
                        "SET DEFINE OFF",
                        "CREATE TABLE \"OST_SCHEMA_HISTORY\" (")
                .endsWith("COMMIT;", "EXIT");
        assertThat(rendered.out()).contains("NLS_LANG");
    }

    @Test
    void should_tell_how_to_run_postgresql_in_one_transaction() {
        var rendered = render("--vendor", "postgresql");

        assertThat(rendered.out())
                .contains("psql -v ON_ERROR_STOP=1 --single-transaction -f ")
                .doesNotContain("COMMIT;")
                .doesNotContain("EXIT")
                .doesNotContain("WHENEVER");
    }

    @Test
    void should_refuse_from_after_to() {
        var rendered = render("--vendor", "postgresql", "--from", "1.8.0", "--to", "1.7.0.006");

        assertThat(rendered.exitCode()).isEqualTo(2);
        assertThat(rendered.err()).contains("--from 1.8.0 is after --to 1.7.0.006");
        assertThat(rendered.out()).isEmpty();
    }

    @Test
    void should_render_only_after_from() {
        var afterPatch = render("--vendor", "postgresql", "--from", "1.7.0.006");
        var afterRelease = render("--vendor", "postgresql", "--from", "1.7.0");

        assertThat(scripts(afterPatch.out())).first().isEqualTo("V1_8_0_001__upload_tables.sql");
        assertThat(afterPatch.out()).doesNotContain("CREATE TABLE \"ost_schema_history\"");
        assertThat(scripts(afterRelease.out())).first().isEqualTo("V1_7_0_001__transaction_actor_tables.sql");
    }

    @Test
    void should_render_nothing_after_the_latest_version() {
        var rendered = render("--vendor", "oracle", "--from", "1.8.0.006");

        assertThat(rendered.exitCode()).isZero();
        assertThat(rendered.out().lines().filter(line -> !line.isBlank()))
                .isNotEmpty()
                .allSatisfy(line -> assertThat(line).startsWith("--"));
    }

    @Test
    void should_stop_at_to() {
        var rendered = render("--vendor", "postgresql", "--to", "1.1.0.006");

        assertThat(scripts(rendered.out())).last().isEqualTo("V1_1_0_006__object_comments.sql");
    }

    @Test
    void should_render_the_repeatables_last_when_requested() {
        var rendered = render(
                "--vendor",
                "oracle",
                "--from",
                "1.8.0.006",
                "--grants",
                "--synonyms",
                "--schema-owner",
                "ostore_owner",
                "--app-user",
                "OSTORE_APP",
                "--synonym-type",
                "PUBLIC");

        assertThat(scripts(rendered.out())).containsExactly("R__ostore_grants.sql", "R__ostore_synonyms.sql");
        assertThat(rendered.out())
                .contains("GRANT SELECT ON OST_SCHEMA_HISTORY TO OSTORE_APP;")
                .contains("CREATE OR REPLACE PUBLIC SYNONYM OST_BUCKET FOR ostore_owner.OST_BUCKET;")
                .contains("DELETE FROM \"OST_SCHEMA_HISTORY\" WHERE \"version\" IS NULL"
                        + " AND \"script\" = 'R__ostore_grants.sql';")
                .doesNotContain("${");
    }

    @Test
    void should_resolve_tablespace_placeholders() {
        var dedicated = render("--vendor", "oracle", "--table-tablespace", "OSTORE_DATA");
        var byDefault = render("--vendor", "oracle");

        assertThat(dedicated.out()).doesNotContain("${").contains("TABLESPACE OSTORE_DATA");
        assertThat(byDefault.out()).doesNotContain("${").doesNotContain("TABLESPACE");
    }

    @Test
    void should_compute_the_checksums_flyway_computes() {
        var privateSynonyms = new DatabaseProperties(
                "OSTORE_DATA",
                "OSTORE_IDX",
                true,
                new Oracle(true, true, "OSTORE_OWNER", "OSTORE_APP", SynonymType.PRIVATE));
        var publicSynonyms = new DatabaseProperties(
                null, null, true, new Oracle(true, true, "OSTORE_OWNER", "OSTORE_APP", SynonymType.PUBLIC));

        var renderedPrivate = render(
                "--vendor",
                "oracle",
                "--table-tablespace",
                "OSTORE_DATA",
                "--index-tablespace",
                "OSTORE_IDX",
                "--grants",
                "--synonyms",
                "--schema-owner",
                "OSTORE_OWNER",
                "--app-user",
                "OSTORE_APP");
        var renderedPublic = render(
                "--vendor",
                "oracle",
                "--grants",
                "--synonyms",
                "--schema-owner",
                "OSTORE_OWNER",
                "--app-user",
                "OSTORE_APP",
                "--synonym-type",
                "PUBLIC");

        assertThat(historyRows(renderedPrivate.out()))
                .hasSize(42)
                .isEqualTo(flywayChecksums("oracle", privateSynonyms));
        assertThat(historyRows(renderedPublic.out())).isEqualTo(flywayChecksums("oracle", publicSynonyms));
        assertThat(historyRows(renderedPublic.out()).get("R__ostore_synonyms.sql"))
                .isNotEqualTo(historyRows(renderedPrivate.out()).get("R__ostore_synonyms.sql"));
        assertThat(historyRows(render("--vendor", "postgresql").out()))
                .isEqualTo(flywayChecksums("postgresql", new DatabaseProperties(null, null, true, null)));
    }

    @Test
    void should_write_the_output_file_in_utf8(@TempDir Path directory) throws Exception {
        var file = directory.resolve("ostore.sql");

        var rendered = render("--vendor", "oracle", "--output", file.toString());

        assertThat(rendered.exitCode()).isZero();
        assertThat(rendered.out()).isEmpty();
        assertThat(Files.readString(file, StandardCharsets.UTF_8))
                .startsWith("--")
                .contains("conteneurs logiques d'objets, chacun rattaché");
    }

    private static Rendered render(String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int exitCode = RenderSqlCommand.run(
                args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Rendered(exitCode, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static List<String> scripts(String sql) {
        return SCRIPT_HEADER.matcher(sql).results().map(match -> match.group(1)).toList();
    }

    private static Map<String, Integer> historyRows(String sql) {
        Map<String, Integer> rows = new LinkedHashMap<>();
        HISTORY_ROW.matcher(sql).results().forEach(match -> rows.put(match.group(1), Integer.valueOf(match.group(2))));
        return rows;
    }

    private static String firstStatement(String sql) {
        return sql.lines()
                .filter(line -> !line.isBlank() && !line.startsWith("--"))
                .findFirst()
                .orElse("");
    }

    /**
     * Sommes de contrôle que calcule le résolveur SQL de Flyway lui-même, sans base, avec les locations et les
     * placeholders de l'application : classes internes de Flyway, utilisées ici comme oracle de test.
     */
    private static Map<String, Integer> flywayChecksums(String vendor, DatabaseProperties database) {
        List<String> locations = new ArrayList<>(List.of(DatabaseProperties.migrationLocation(vendor)));
        locations.addAll(database.optionalOracleLocations());
        FluentConfiguration configuration = Flyway.configure()
                .locations(locations.toArray(String[]::new))
                .placeholders(database.flywayPlaceholders());
        var parsingContext = new ParsingContext();
        String url = vendor.equals("oracle") ? "jdbc:oracle:thin:@localhost:1521/FREEPDB1" : "jdbc:postgresql://x/y";
        var databaseType = DatabaseTypeRegister.getDatabaseTypesForUrl(url, configuration).stream()
                .filter(DatabaseType.class::isInstance)
                .map(DatabaseType.class::cast)
                .findFirst()
                .orElseThrow();
        var resolver = new SqlMigrationResolver(
                new Scanner<>(JavaMigration.class, configuration, configuration.getLocations()),
                null,
                databaseType.createSqlScriptFactory(configuration, parsingContext),
                configuration,
                parsingContext);
        Map<String, Integer> checksums = new LinkedHashMap<>();
        for (ResolvedMigration migration : resolver.resolveMigrations(null)) {
            checksums.put(migration.getScript(), migration.getChecksum());
        }
        return checksums;
    }

    private record Rendered(int exitCode, String out, String err) {}
}
