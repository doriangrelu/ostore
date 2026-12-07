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

/**
 * Oracle : table d'historique de Flyway ({@code OST_SCHEMA_HISTORY}), créée comme le fait Flyway 12, dans le
 * tablespace par défaut du propriétaire (l'application ne fixe pas {@code spring.flyway.tablespace}) ; le fichier
 * s'applique par SQL*Plus ou SQLcl, que ses directives de tête arrêtent à la première erreur. Oracle valide chaque
 * instruction DDL : le {@code COMMIT} final valide les dernières lignes d'historique, puis {@code EXIT} rend la main
 * au shell (sans lui, SQL*Plus resterait à l'invite).
 */
record OracleHistoryDialect() implements HistoryDialect {

    @Override
    public String vendor() {
        return "oracle";
    }

    @Override
    public String table() {
        return HistoryDialect.quoted(true);
    }

    @Override
    public String createTable() {
        String table = table();
        return """
                CREATE TABLE %1$s (
                    "installed_rank" INT NOT NULL,
                    "version" VARCHAR2(50),
                    "description" VARCHAR2(200) NOT NULL,
                    "type" VARCHAR2(20) NOT NULL,
                    "script" VARCHAR2(1000) NOT NULL,
                    "checksum" INT,
                    "installed_by" VARCHAR2(100) NOT NULL,
                    "installed_on" TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
                    "execution_time" INT NOT NULL,
                    "success" NUMBER(1) NOT NULL,
                    CONSTRAINT "%2$s_pk" PRIMARY KEY ("installed_rank")
                );
                CREATE INDEX "%2$s_s_idx" ON %1$s ("success");
                """.formatted(table, table.replace("\"", ""));
    }

    @Override
    public String runInstructions() {
        return """
                -- Apply it with SQL*Plus or SQLcl (sqlplus <owner>@<database> @<file>), with a UTF-8 client for the
                -- accented table comments (NLS_LANG=.AL32UTF8 for SQL*Plus).
                -- WHENEVER SQLERROR stops at the first error, so that a failed script is never followed by its history
                -- row; SET DEFINE OFF leaves & uninterpreted; the final EXIT returns to the shell. Oracle commits each
                -- DDL statement: a script interrupted midway leaves its earlier statements in place, to drop before applying the rendered SQL again
                -- --from the last version recorded in OST_SCHEMA_HISTORY.
                """;
    }

    @Override
    public String prelude() {
        return """
                WHENEVER SQLERROR EXIT FAILURE ROLLBACK
                SET DEFINE OFF
                """;
    }

    @Override
    public String epilogue() {
        return """
                COMMIT;
                EXIT
                """;
    }

    @Override
    public String currentUser() {
        return "USER";
    }

    @Override
    public String successTrue() {
        return "1";
    }
}
