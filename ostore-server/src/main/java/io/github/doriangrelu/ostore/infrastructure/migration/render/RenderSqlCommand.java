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

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Commande {@code render-sql} : rend le SQL des migrations à appliquer à part (ADR-0005), sans connexion à la base ni
 * contexte Spring.
 *
 * <pre>{@code
 * java -jar ostore-server.jar render-sql --vendor oracle --from 1.7.0.006 --output ostore.sql
 * }</pre>
 */
public final class RenderSqlCommand {

    /** Premier argument du jar qui lance la commande plutôt que l'application. */
    public static final String NAME = "render-sql";

    /** SQL rendu. */
    public static final int OK = 0;

    /** Rendu impossible (script illisible, placeholder sans valeur, fichier de sortie non écrit). */
    public static final int FAILURE = 1;

    /** Argument inconnu, manquant ou invalide : l'aide est affichée. */
    public static final int USAGE = 2;

    private static final List<String> HELP_OPTIONS = List.of("--help", "-h");

    private static final String HELP = """
            Usage: java -jar ostore-server.jar render-sql --vendor oracle|postgresql [options]

            Renders the OStore schema migrations as SQL, placeholders resolved, followed by the Flyway history rows,
            to apply separately with the schema owner account. OStore then starts on it with
            ostore.database.migrate=false. No database connection is opened. Apply it so that it stops at the first
            error (psql -v ON_ERROR_STOP=1 --single-transaction; SQL*Plus or SQLcl for Oracle): the header of the
            rendered SQL tells how.

            Options:
              --vendor oracle|postgresql     database vendor (required)
              --from <version>               last version already applied: renders the later migrations only,
                                             without creating the history table (default: everything)
              --to <version>                 last version to render, included (default: the latest)
                                             Versions compare as in Flyway (1.8.0 < 1.8.0.001); a version that
                                             matches no script is accepted.
              --table-tablespace <name>      Oracle: tablespace of the tables (ostore.database.table-tablespace)
              --index-tablespace <name>      Oracle: tablespace of the indexes (ostore.database.index-tablespace)
              --grants                       Oracle: grants to the application account
                                             (ostore.database.oracle.grants)
              --synonyms                     Oracle: synonyms for the application account
                                             (ostore.database.oracle.synonyms)
              --schema-owner <name>          Oracle: schema owner, required by --grants and --synonyms
              --app-user <name>              Oracle: application account, required by --grants and --synonyms
              --synonym-type PRIVATE|PUBLIC  Oracle: synonym scope (default: PRIVATE)
              --output <file>                writes the SQL to this file, in UTF-8 (default: standard output)
              --help                         prints this help

            Exit codes: 0 rendered, 1 failure, 2 invalid arguments.
            """;

    private RenderSqlCommand() {}

    /**
     * Exécute la commande depuis {@code main} : le SQL part seul sur la sortie standard, en UTF-8 ; tout ce qui y serait
     * écrit d'autre (journaux d'une bibliothèque) est renvoyé sur la sortie d'erreur.
     *
     * @param args arguments, sans le nom de la commande
     * @return le code de sortie du processus
     */
    public static int runFromCommandLine(String[] args) {
        var sql = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        System.setOut(System.err);
        return run(args, sql, System.err);
    }

    /**
     * Exécute la commande.
     *
     * @param args arguments, sans le nom de la commande
     * @param out sortie du SQL (sauf {@code --output}) et de l'aide demandée
     * @param err sortie des erreurs et de l'aide sur argument invalide
     * @return {@link #OK}, {@link #FAILURE} ou {@link #USAGE}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (List.of(args).stream().anyMatch(HELP_OPTIONS::contains)) {
            out.print(HELP);
            out.flush();
            return OK;
        }
        RenderOptions options;
        try {
            options = RenderOptions.parse(args);
        } catch (IllegalArgumentException e) {
            err.println(NAME + ": " + e.getMessage());
            err.println();
            err.print(HELP);
            err.flush();
            return USAGE;
        }
        try {
            write(SqlRenderer.render(options), options.output(), out);
            return OK;
        } catch (IOException | RuntimeException e) {
            err.println(NAME + ": " + e.getMessage());
            err.flush();
            return FAILURE;
        }
    }

    private static void write(String sql, @Nullable Path output, PrintStream out) throws IOException {
        if (output != null) {
            Files.writeString(output, sql, StandardCharsets.UTF_8);
            return;
        }
        out.print(sql);
        out.flush();
    }
}
