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
import org.jspecify.annotations.Nullable;

/**
 * Particularités d'un SGBD dans le SQL rendu : la table d'historique de Flyway (sa création, dans la forme que Flyway
 * lui donne, et ses lignes), et l'exécution du fichier par l'outil du DBA (consigne, directives de tête et de fin).
 *
 * <p>Le fichier doit s'arrêter à la première erreur : sinon, un script en échec serait suivi de sa ligne d'historique,
 * et l'application validerait un schéma incomplet.
 *
 * <p>La table s'appelle {@code OST_SCHEMA_HISTORY}, dans la casse native du SGBD, comme l'application la configure
 * (ADR-0005). Elle n'est jamais qualifiée par un schéma : le SQL rendu s'exécute avec le compte propriétaire, comme
 * les scripts eux-mêmes.
 */
sealed interface HistoryDialect permits PostgresqlHistoryDialect, OracleHistoryDialect {

    /**
     * Dialecte d'un SGBD.
     *
     * @param vendor {@code postgresql} ou {@code oracle}
     * @return le dialecte
     * @throws IllegalArgumentException pour un autre SGBD
     */
    static HistoryDialect of(String vendor) {
        return switch (vendor) {
            case "postgresql" -> new PostgresqlHistoryDialect();
            case "oracle" -> new OracleHistoryDialect();
            default -> throw new IllegalArgumentException("--vendor must be oracle or postgresql: " + vendor);
        };
    }

    /** SGBD, tel qu'il nomme le répertoire des scripts ({@code db/migration/{vendor}}). */
    String vendor();

    /** Nom de la table d'historique, entre guillemets, dans la casse native du SGBD. */
    String table();

    /** Création de la table d'historique, sa clé primaire et son index, comme Flyway les crée. */
    String createTable();

    /**
     * Consigne d'exécution, en lignes de commentaire SQL terminées par {@code \n} : commande qui s'arrête à la première
     * erreur, encodage du client (les commentaires des tables sont accentués).
     */
    String runInstructions();

    /** Directives de l'outil du DBA en tête du SQL, avant toute instruction, ou chaîne vide. */
    String prelude();

    /** Fin du SQL, après la dernière instruction, ou chaîne vide. */
    String epilogue();

    /** Expression SQL de l'utilisateur de la session ({@code installed_by}). */
    String currentUser();

    /** Valeur SQL de la colonne {@code success} pour une migration réussie. */
    String successTrue();

    /**
     * Ligne d'historique d'un script appliqué : rang suivant le plus grand, utilisateur de la session, durée nulle.
     *
     * @param row version, description, script et somme de contrôle
     * @return l'{@code INSERT}, terminé par {@code ;}
     */
    default String insert(HistoryRow row) {
        return "INSERT INTO " + table()
                + " (\"installed_rank\", \"version\", \"description\", \"type\", \"script\", \"checksum\","
                + " \"installed_by\", \"execution_time\", \"success\")\n"
                + "SELECT COALESCE(MAX(\"installed_rank\"), 0) + 1, " + literal(row.version()) + ", "
                + literal(row.description()) + ", 'SQL', " + literal(row.script()) + ", " + row.checksum() + ", "
                + currentUser() + ", 0, " + successTrue() + " FROM " + table() + ";";
    }

    /**
     * Ligne d'historique d'un script répétable : elle remplace celle du même script, pour qu'une nouvelle application
     * (autres placeholders) ne laisse qu'une ligne par script.
     *
     * @param row description, script et somme de contrôle, sans version
     * @return le {@code DELETE} puis l'{@code INSERT}, chacun terminé par {@code ;}
     */
    default String replace(HistoryRow row) {
        return "DELETE FROM " + table() + " WHERE \"version\" IS NULL AND \"script\" = " + literal(row.script()) + ";\n"
                + insert(row);
    }

    /**
     * Nom de la table d'historique de l'application ({@link DatabaseProperties#flywayHistoryTable(boolean)}), entre
     * guillemets comme Flyway le cite.
     */
    static String quoted(boolean oracle) {
        return "\"" + DatabaseProperties.flywayHistoryTable(oracle) + "\"";
    }

    private static String literal(@Nullable String value) {
        return value == null ? "NULL" : "'" + value.replace("'", "''") + "'";
    }
}
