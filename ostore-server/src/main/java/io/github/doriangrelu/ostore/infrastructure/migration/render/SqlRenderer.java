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

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.Configuration;
import org.flywaydb.core.api.resource.LoadableResource;
import org.flywaydb.core.internal.parser.ParsingContext;
import org.flywaydb.core.internal.resolver.ChecksumCalculator;

/**
 * SQL rendu : la consigne d'exécution et les directives de l'outil du DBA ({@link HistoryDialect#prelude()}), la table
 * d'historique (rendu complet), puis chaque script, sous un en-tête qui donne sa version (sa description pour un
 * répétable) et son fichier, placeholders résolus, suivi de sa ligne d'historique ; enfin
 * {@link HistoryDialect#epilogue()}. Rien de tout cela quand il n'y a rien à appliquer.
 *
 * <p>La résolution des placeholders et la somme de contrôle sont celles de Flyway, pour ne pas diverger :
 *
 * <ul>
 *   <li>placeholders : le lecteur de Flyway ({@link LoadableResource#createPlaceholderReplacingLoadableResource}), avec
 *       les placeholders de {@code DatabaseProperties#flywayPlaceholders()} ; un placeholder sans valeur (dont ceux de
 *       Flyway, {@code ${flyway:user}}…, inconnus hors ligne) fait échouer le rendu, comme il ferait échouer Flyway ;
 *   <li>somme de contrôle : {@code ChecksumCalculator} de Flyway, classe interne faute d'API publique qui la calcule
 *       sans base, sur le texte brut d'un script versionné et sur le texte résolu d'un répétable, comme le résolveur
 *       SQL de Flyway 12 (le test unitaire de la commande compare les deux).
 * </ul>
 */
final class SqlRenderer {

    private final RenderOptions options;

    private final Configuration flyway;

    private SqlRenderer(RenderOptions options) {
        this.options = options;
        this.flyway = Flyway.configure(SqlRenderer.class.getClassLoader())
                .placeholders(options.database().flywayPlaceholders());
    }

    /**
     * Rend le SQL des migrations choisies.
     *
     * @param options SGBD, versions et options de déploiement
     * @return le SQL, en lignes terminées par {@code \n}
     */
    static String render(RenderOptions options) {
        return new SqlRenderer(options).render();
    }

    private String render() {
        var dialect = options.dialect();
        List<MigrationScript> scripts =
                MigrationScripts.between(MigrationScripts.load(options.locations()), options.from(), options.to());
        var sql = new StringBuilder(header());
        boolean createsHistory = options.from() == null;
        if (!createsHistory && scripts.isEmpty()) {
            return sql.append("\n-- Nothing to apply: no migration in this range.\n")
                    .toString();
        }
        sql.append(dialect.runInstructions()).append(dialect.prelude());
        if (createsHistory) {
            sql.append("\n-- Flyway schema history table\n").append(dialect.createTable());
        }
        for (MigrationScript script : scripts) {
            String resolved = resolve(script);
            sql.append("\n-- ").append(scriptHeader(script)).append('\n');
            sql.append(resolved);
            if (!resolved.endsWith("\n")) {
                sql.append('\n');
            }
            var row = new HistoryRow(
                    Objects.toString(script.version(), null),
                    script.description(),
                    script.script(),
                    checksum(script, resolved));
            sql.append('\n')
                    .append(script.versioned() ? dialect.insert(row) : dialect.replace(row))
                    .append('\n');
        }
        if (scripts.isEmpty()) {
            sql.append("\n-- Nothing to apply: no migration in this range.\n");
        }
        String epilogue = dialect.epilogue();
        if (!epilogue.isEmpty()) {
            sql.append('\n').append(epilogue);
        }
        return sql.toString();
    }

    /** En-tête d'un script : sa version, ou sa description pour un répétable, puis son fichier. */
    private static String scriptHeader(MigrationScript script) {
        String version = script.versioned() ? String.valueOf(script.version()) : script.description();
        return version + " " + script.script();
    }

    private String header() {
        String from = options.from() == null ? "from scratch" : "after " + options.from();
        String to = options.to() == null ? "the latest version" : options.to().toString();
        return """
                -- OStore schema for %s, rendered by render-sql: migrations %s up to %s.
                -- Run with the schema owner account, then start OStore with ostore.database.migrate=false.
                """.formatted(options.dialect().vendor(), from, to);
    }

    private String resolve(MigrationScript script) {
        var resolving = LoadableResource.createPlaceholderReplacingLoadableResource(
                new ScriptResource(script.script(), script.content()), flyway, new ParsingContext());
        try (Reader reader = resolving.read()) {
            var resolved = new StringWriter();
            reader.transferTo(resolved);
            return resolved.toString();
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to resolve the placeholders of " + script.script(), e);
        }
    }

    /** Texte brut pour un versionné, texte résolu pour un répétable : ce que Flyway 12 somme. */
    private static int checksum(MigrationScript script, String resolved) {
        String summed = script.versioned() ? script.content() : resolved;
        return ChecksumCalculator.calculate(new ScriptResource(script.script(), summed));
    }

    /** Script en mémoire, sous la forme que lisent le lecteur de placeholders et le calcul de somme de Flyway. */
    private static final class ScriptResource extends LoadableResource {

        private final String path;

        private final String content;

        ScriptResource(String path, String content) {
            this.path = path;
            this.content = content;
        }

        @Override
        public Reader read() {
            return new StringReader(content);
        }

        @Override
        public String getAbsolutePath() {
            return path;
        }

        @Override
        public String getAbsolutePathOnDisk() {
            return path;
        }

        @Override
        public String getFilename() {
            return path.substring(path.lastIndexOf('/') + 1);
        }

        @Override
        public String getRelativePath() {
            return path;
        }
    }
}
