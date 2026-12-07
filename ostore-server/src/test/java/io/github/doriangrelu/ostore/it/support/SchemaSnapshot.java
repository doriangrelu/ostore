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
package io.github.doriangrelu.ostore.it.support;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Photographie d'un schéma, pour comparer deux bases : tables, colonnes, index, clés primaires et étrangères (métadonnées
 * JDBC), requêtes de catalogue propres au SGBD (contraintes, tablespaces) et lignes de la table d'historique de Flyway
 * (rang, version, description, type, script, somme de contrôle, succès).
 *
 * <p>Chaque section est une liste de lignes texte triée (l'historique, dans l'ordre des rangs) : une différence se lit
 * directement dans le message d'AssertJ.
 */
public final class SchemaSnapshot {

    private SchemaSnapshot() {}

    /**
     * Photographie du schéma du compte.
     *
     * @param database compte propriétaire du schéma
     * @param historyTable table d'historique, dans la casse native ({@code ost_schema_history}, {@code OST_SCHEMA_HISTORY})
     * @param catalogQueries requêtes de catalogue propres au SGBD, dont chaque ligne est comparée
     * @return les sections, par nom
     */
    public static Map<String, List<String>> of(TestDatabase database, String historyTable, List<String> catalogQueries)
            throws SQLException {
        Map<String, List<String>> sections = new LinkedHashMap<>();
        try (Connection connection = database.dataSource().getConnection()) {
            var metadata = connection.getMetaData();
            String catalog = connection.getCatalog();
            String schema = connection.getSchema();
            List<String> tables =
                    rows(metadata.getTables(catalog, schema, "%", new String[] {"TABLE"}), "TABLE_NAME").stream()
                            .filter(table -> !table.startsWith("BIN$"))
                            .sorted()
                            .toList();
            sections.put("tables", tables);
            sections.put(
                    "columns",
                    forEachTable(
                            tables,
                            table -> rows(
                                    metadata.getColumns(catalog, schema, table, "%"),
                                    "TABLE_NAME",
                                    "COLUMN_NAME",
                                    "TYPE_NAME",
                                    "COLUMN_SIZE",
                                    "DECIMAL_DIGITS",
                                    "IS_NULLABLE")));
            sections.put("indexes", forEachTable(tables, table -> indexes(metadata, catalog, schema, table)));
            sections.put(
                    "primary keys",
                    forEachTable(
                            tables,
                            table -> rows(
                                    metadata.getPrimaryKeys(catalog, schema, table),
                                    "TABLE_NAME",
                                    "PK_NAME",
                                    "COLUMN_NAME",
                                    "KEY_SEQ")));
            sections.put(
                    "foreign keys",
                    forEachTable(
                            tables,
                            table -> rows(
                                    metadata.getImportedKeys(catalog, schema, table),
                                    "FKTABLE_NAME",
                                    "FK_NAME",
                                    "FKCOLUMN_NAME",
                                    "PKTABLE_NAME",
                                    "PKCOLUMN_NAME",
                                    "DELETE_RULE")));
        }
        var jdbc = database.jdbc();
        for (String query : catalogQueries) {
            sections.put(
                    query,
                    jdbc.queryForList(query).stream()
                            .map(row ->
                                    row.values().stream().map(String::valueOf).collect(Collectors.joining(" | ")))
                            .sorted()
                            .toList());
        }
        sections.put(
                "history",
                jdbc
                        .queryForList("SELECT \"installed_rank\", \"version\", \"description\", \"type\","
                                + " \"script\", \"checksum\", \"success\" FROM \"" + historyTable + "\""
                                + " ORDER BY \"installed_rank\"")
                        .stream()
                        .map(row -> row.values().stream().map(String::valueOf).collect(Collectors.joining(" | ")))
                        .toList());
        return sections;
    }

    private static List<String> indexes(DatabaseMetaData metadata, String catalog, String schema, String table)
            throws SQLException {
        // approximate = true : Oracle n'analyse pas la table pour répondre
        try (ResultSet indexes = metadata.getIndexInfo(catalog, schema, table, false, true)) {
            List<String> rows = new ArrayList<>();
            while (indexes.next()) {
                if (indexes.getString("INDEX_NAME") != null) {
                    rows.add(String.join(
                            " | ",
                            indexes.getString("TABLE_NAME"),
                            indexes.getString("INDEX_NAME"),
                            indexes.getString("NON_UNIQUE"),
                            indexes.getString("ORDINAL_POSITION"),
                            indexes.getString("COLUMN_NAME")));
                }
            }
            return rows;
        }
    }

    private static List<String> forEachTable(List<String> tables, TableQuery query) throws SQLException {
        List<String> rows = new ArrayList<>();
        for (String table : tables) {
            rows.addAll(query.rows(table));
        }
        return rows.stream().sorted().toList();
    }

    private static List<String> rows(ResultSet resultSet, String... columns) throws SQLException {
        try (resultSet) {
            List<String> rows = new ArrayList<>();
            while (resultSet.next()) {
                List<String> values = new ArrayList<>();
                for (String column : columns) {
                    values.add(resultSet.getString(column));
                }
                rows.add(String.join(" | ", values));
            }
            return List.copyOf(rows);
        }
    }

    @FunctionalInterface
    private interface TableQuery {
        List<String> rows(String table) throws SQLException;
    }
}
