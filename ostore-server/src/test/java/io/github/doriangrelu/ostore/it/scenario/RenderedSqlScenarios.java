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

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import io.github.doriangrelu.ostore.it.client.OStoreRestClient;
import io.github.doriangrelu.ostore.it.support.ApplicationLauncher;
import io.github.doriangrelu.ostore.it.support.RenderedSql;
import io.github.doriangrelu.ostore.it.support.SchemaMigrations;
import io.github.doriangrelu.ostore.it.support.SchemaSnapshot;
import io.github.doriangrelu.ostore.it.support.TestDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpMethod;

/**
 * SQL rendu par {@code render-sql} (ADR-0005), appliqué à part : il construit le même schéma que Flyway, lignes
 * d'historique comprises, et l'application démarre dessus en validation sans rien re-migrer.
 *
 * <p>Chaque scénario compare une base migrée par Flyway (configurée comme l'application, {@link SchemaMigrations}) à
 * une base qui reçoit le SQL rendu, dans le même conteneur. Écrit une fois, exécuté sur chaque SGBD.
 */
public interface RenderedSqlScenarios {

    /** Base vide, propre à l'appel (base PostgreSQL ou compte Oracle). */
    TestDatabase emptyDatabase();

    /** Options de déploiement, communes à Flyway et au rendu (tablespaces Oracle). */
    DatabaseProperties deployment();

    /** Arguments de {@code render-sql} qui correspondent à {@link #deployment()}, SGBD compris. */
    List<String> renderArguments();

    /** Propriétés de l'application qui correspondent à {@link #deployment()}. */
    List<String> applicationProperties();

    /** Requêtes de catalogue du SGBD comparées en plus des métadonnées JDBC (contraintes, tablespaces). */
    List<String> catalogQueries();

    /** Table d'historique dans la casse native du SGBD. */
    String historyTable();

    @Test
    default void should_build_the_same_schema_as_flyway() throws Exception {
        // Given : une base migrée par Flyway, et une base vide
        var migrated = emptyDatabase();
        var rendered = emptyDatabase();
        SchemaMigrations.configure(migrated.dataSource(), deployment()).load().migrate();

        // When : le SQL complet est rendu puis appliqué à la base vide
        RenderedSql.apply(rendered, RenderedSql.render(renderArguments().toArray(String[]::new)));

        // Then : même schéma et même historique que Flyway, et l'application démarre dessus sans rien re-migrer
        assertThat(snapshot(rendered)).isEqualTo(snapshot(migrated));
        assertApplicationStartsWithoutMigrating(rendered);
    }

    @Test
    default void should_upgrade_incrementally() throws Exception {
        // Given : une base migrée par Flyway, et une base restée à la 1.6.0.006
        var migrated = emptyDatabase();
        var upgraded = emptyDatabase();
        SchemaMigrations.configure(migrated.dataSource(), deployment()).load().migrate();
        SchemaMigrations.configure(upgraded.dataSource(), deployment())
                .target("1.6.0.006")
                .load()
                .migrate();

        // When : le SQL des versions suivantes est rendu puis appliqué
        var arguments = Stream.concat(renderArguments().stream(), Stream.of("--from", "1.6.0.006"));
        RenderedSql.apply(upgraded, RenderedSql.render(arguments.toArray(String[]::new)));

        // Then : même schéma et même historique que Flyway, et l'application démarre dessus sans rien re-migrer
        assertThat(snapshot(upgraded)).isEqualTo(snapshot(migrated));
        assertApplicationStartsWithoutMigrating(upgraded);
    }

    private Map<String, List<String>> snapshot(TestDatabase database) throws Exception {
        return SchemaSnapshot.of(database, historyTable(), catalogQueries());
    }

    /**
     * L'application démarre en validation ({@code migrate=false}) et sert l'API ; puis, en migration
     * ({@code migrate=true}), Flyway n'applique rien : l'historique ne change pas.
     */
    private void assertApplicationStartsWithoutMigrating(TestDatabase database) {
        try (var context = start(database, "ostore.database.migrate=false")) {
            var listed = new OStoreRestClient(ApplicationLauncher.baseUrl(context))
                    .exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);
            assertThat(listed.getStatusCode().value()).isEqualTo(200);
        }
        var history = "SELECT COUNT(*) FROM \"" + historyTable() + "\"";
        Integer before = database.jdbc().queryForObject(history, Integer.class);

        start(database, "ostore.database.migrate=true").close();

        assertThat(database.jdbc().queryForObject(history, Integer.class)).isEqualTo(before);
    }

    private ConfigurableApplicationContext start(TestDatabase database, String migrate) {
        List<String> properties = new ArrayList<>(applicationProperties());
        properties.add(migrate);
        return ApplicationLauncher.start(
                database.jdbcUrl(), database.username(), database.password(), properties.toArray(String[]::new));
    }
}
