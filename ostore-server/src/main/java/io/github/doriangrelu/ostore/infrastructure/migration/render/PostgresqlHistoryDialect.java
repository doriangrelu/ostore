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
 * PostgreSQL : table d'historique de Flyway ({@code ost_schema_history}), créée comme le fait Flyway 12 ; le fichier
 * s'applique par {@code psql} en une transaction qui s'arrête à la première erreur (le DDL de PostgreSQL est
 * transactionnel : tout ou rien).
 */
record PostgresqlHistoryDialect() implements HistoryDialect {

    @Override
    public String vendor() {
        return "postgresql";
    }

    @Override
    public String table() {
        return HistoryDialect.quoted(false);
    }

    @Override
    public String createTable() {
        String table = table();
        return """
                CREATE TABLE %1$s (
                    "installed_rank" INT NOT NULL,
                    "version" VARCHAR(50),
                    "description" VARCHAR(200) NOT NULL,
                    "type" VARCHAR(20) NOT NULL,
                    "script" VARCHAR(1000) NOT NULL,
                    "checksum" INTEGER,
                    "installed_by" VARCHAR(100) NOT NULL,
                    "installed_on" TIMESTAMP NOT NULL DEFAULT now(),
                    "execution_time" INTEGER NOT NULL,
                    "success" BOOLEAN NOT NULL
                );
                ALTER TABLE %1$s ADD CONSTRAINT "%2$s_pk" PRIMARY KEY ("installed_rank");
                CREATE INDEX "%2$s_s_idx" ON %1$s ("success");
                """.formatted(table, table.replace("\"", ""));
    }

    @Override
    public String runInstructions() {
        return """
                -- Apply it in a single transaction that stops at the first error, so that a failed script is never
                -- followed by its history row (nothing is applied on error):
                --   psql -v ON_ERROR_STOP=1 --single-transaction -f <file>
                -- The file is in UTF-8 (accented table comments): with a non-UTF-8 client, set PGCLIENTENCODING=UTF8.
                """;
    }

    @Override
    public String prelude() {
        return "";
    }

    @Override
    public String epilogue() {
        return "";
    }

    @Override
    public String currentUser() {
        return "current_user";
    }

    @Override
    public String successTrue() {
        return "TRUE";
    }
}
