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

import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.infrastructure.migration.render.RenderSqlCommand;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * SQL rendu par la commande {@code render-sql}, puis appliqué comme le ferait un DBA : instruction par instruction,
 * découpé sur les {@code ;} de fin de ligne, sans les lignes de commentaire ni les directives de SQL*Plus du rendu
 * Oracle ({@code WHENEVER SQLERROR}, {@code SET DEFINE OFF}, {@code EXIT}), que JDBC ne connaît pas : il s'arrête de lui-même à la
 * première erreur.
 */
public final class RenderedSql {

    private static final Pattern SQLPLUS_DIRECTIVE = Pattern.compile("((WHENEVER SQLERROR|SET DEFINE) .*|EXIT)");

    private static final Pattern END_OF_STATEMENT = Pattern.compile(";[ \\t]*\\r?$", Pattern.MULTILINE);

    private RenderedSql() {}

    /**
     * Rend le SQL ; la commande doit réussir.
     *
     * @param args arguments de la commande, sans son nom
     * @return le SQL rendu
     */
    public static String render(String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int exitCode = RenderSqlCommand.run(
                args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertThat(exitCode).as(err.toString(StandardCharsets.UTF_8)).isEqualTo(RenderSqlCommand.OK);
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Applique le SQL rendu, une instruction à la fois (Oracle refuse le {@code ;} final par JDBC).
     *
     * @param database compte qui exécute le SQL, propriétaire du schéma
     * @param sql SQL rendu
     */
    public static void apply(TestDatabase database, String sql) {
        JdbcTemplate jdbc = database.jdbc();
        statements(sql).forEach(jdbc::execute);
    }

    private static List<String> statements(String sql) {
        String withoutComments = sql.lines()
                .filter(line -> !line.strip().startsWith("--"))
                .filter(line -> !SQLPLUS_DIRECTIVE.matcher(line.strip()).matches())
                .collect(Collectors.joining("\n"));
        return Arrays.stream(END_OF_STATEMENT.split(withoutComments))
                .map(String::strip)
                .filter(statement -> !statement.isEmpty())
                .toList();
    }
}
