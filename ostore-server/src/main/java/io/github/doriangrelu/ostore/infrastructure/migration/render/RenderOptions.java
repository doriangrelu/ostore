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

import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.Oracle;
import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties.SynonymType;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationVersion;
import org.jspecify.annotations.Nullable;

/**
 * Arguments de {@code render-sql}.
 *
 * <p>Les options de déploiement (tablespaces, droits et synonymes Oracle) construisent un {@link DatabaseProperties} :
 * mêmes validations (identifiants SQL) et mêmes placeholders que l'application.
 *
 * @param dialect table d'historique du SGBD visé
 * @param from dernière version déjà appliquée ({@code --from}), {@code null} pour tout rendre
 * @param to dernière version à rendre ({@code --to}), {@code null} pour aller jusqu'à la plus récente
 * @param database options de déploiement du schéma, comme {@code ostore.database.*}
 * @param output fichier de sortie ({@code --output}), {@code null} pour la sortie standard
 */
record RenderOptions(
        HistoryDialect dialect,
        @Nullable MigrationVersion from,
        @Nullable MigrationVersion to,
        DatabaseProperties database,
        @Nullable Path output) {

    private static final Set<String> VALUED = Set.of(
            "--vendor",
            "--from",
            "--to",
            "--table-tablespace",
            "--index-tablespace",
            "--schema-owner",
            "--app-user",
            "--synonym-type",
            "--output");

    private static final Set<String> FLAGS = Set.of("--grants", "--synonyms");

    private static final String CLASSPATH = "classpath:";

    /**
     * Lit les arguments de la commande.
     *
     * @param args arguments, sans le nom de la commande
     * @return les options
     * @throws IllegalArgumentException sur un argument inconnu, manquant ou invalide
     */
    static RenderOptions parse(String[] args) {
        Map<String, String> values = new HashMap<>();
        Set<String> flags = new HashSet<>();
        for (int index = 0; index < args.length; index++) {
            String argument = args[index];
            if (FLAGS.contains(argument)) {
                flags.add(argument);
            } else if (VALUED.contains(argument) && index + 1 < args.length) {
                values.put(argument, args[++index]);
            } else if (VALUED.contains(argument)) {
                throw new IllegalArgumentException(argument + " requires a value");
            } else {
                throw new IllegalArgumentException("unknown argument: " + argument);
            }
        }
        return of(values, flags);
    }

    /** Locations du classpath à lire, sans préfixe : les scripts du SGBD, puis les répétables Oracle demandés. */
    List<String> locations() {
        List<String> locations = new ArrayList<>();
        locations.add(DatabaseProperties.migrationLocation(dialect.vendor()));
        locations.addAll(database.optionalOracleLocations());
        return locations.stream()
                .map(location -> location.substring(CLASSPATH.length()))
                .toList();
    }

    private static RenderOptions of(Map<String, String> values, Set<String> flags) {
        String vendor = values.get("--vendor");
        if (vendor == null) {
            throw new IllegalArgumentException("--vendor is required");
        }
        var dialect = HistoryDialect.of(vendor);
        var oracle = new Oracle(
                flags.contains("--grants"),
                flags.contains("--synonyms"),
                values.get("--schema-owner"),
                values.get("--app-user"),
                synonymType(values.get("--synonym-type")));
        if (oracle.enabled() && !(dialect instanceof OracleHistoryDialect)) {
            throw new IllegalArgumentException("--grants and --synonyms apply to Oracle only");
        }
        var database = new DatabaseProperties(
                values.get("--table-tablespace"), values.get("--index-tablespace"), false, oracle);
        String output = values.get("--output");
        var from = version("--from", values.get("--from"));
        var to = version("--to", values.get("--to"));
        if (from != null && to != null && from.isNewerThan(to)) {
            throw new IllegalArgumentException("--from %s is after --to %s".formatted(from, to));
        }
        return new RenderOptions(dialect, from, to, database, output == null ? null : Path.of(output));
    }

    private static @Nullable SynonymType synonymType(@Nullable String value) {
        if (value == null) {
            return null;
        }
        try {
            return SynonymType.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("--synonym-type must be PRIVATE or PUBLIC: " + value, e);
        }
    }

    private static @Nullable MigrationVersion version(String option, @Nullable String value) {
        if (value == null) {
            return null;
        }
        try {
            return MigrationVersion.fromVersion(value);
        } catch (FlywayException e) {
            throw new IllegalArgumentException(option + " is not a Flyway version: " + value, e);
        }
    }
}
