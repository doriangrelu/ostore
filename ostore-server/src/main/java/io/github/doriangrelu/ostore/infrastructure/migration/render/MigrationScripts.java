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
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.flywaydb.core.api.MigrationVersion;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Scripts SQL des locations Flyway, lus sur le classpath comme Flyway les lit (conventions par défaut : préfixes
 * {@code V} et {@code R}, séparateur {@code __}, suffixe {@code .sql}, sous-répertoires compris) et rangés dans son
 * ordre : les versionnés par version croissante, puis les répétables par description.
 */
final class MigrationScripts {

    private static final String VERSIONED_PREFIX = "V";

    private static final String REPEATABLE_PREFIX = "R";

    private static final String SEPARATOR = "__";

    private static final String SUFFIX = ".sql";

    private static final String BYTE_ORDER_MARK = "﻿";

    private static final Comparator<MigrationScript> FLYWAY_ORDER = Comparator.comparing(
                    MigrationScript::version, Comparator.nullsLast(Comparator.<MigrationVersion>naturalOrder()))
            .thenComparing(MigrationScript::description);

    private MigrationScripts() {}

    /**
     * Scripts des locations, dans l'ordre de Flyway.
     *
     * @param locations locations du classpath, sans préfixe ({@code db/migration/oracle})
     * @return les scripts, versionnés puis répétables
     */
    static List<MigrationScript> load(List<String> locations) {
        var resolver = new PathMatchingResourcePatternResolver(MigrationScripts.class.getClassLoader());
        List<MigrationScript> scripts = new ArrayList<>();
        for (String location : locations) {
            for (Resource resource : resources(resolver, location)) {
                read(location, resource).ifPresent(scripts::add);
            }
        }
        scripts.sort(FLYWAY_ORDER);
        return List.copyOf(scripts);
    }

    /**
     * Scripts à appliquer entre deux versions : versionnés strictement après {@code from} et jusqu'à {@code to}
     * inclus, répétables toujours.
     *
     * @param scripts scripts dans l'ordre de Flyway
     * @param from dernière version déjà appliquée, {@code null} pour tout appliquer
     * @param to dernière version à appliquer, {@code null} pour aller jusqu'à la plus récente
     * @return les scripts retenus, dans le même ordre
     */
    static List<MigrationScript> between(
            List<MigrationScript> scripts, @Nullable MigrationVersion from, @Nullable MigrationVersion to) {
        return scripts.stream()
                .filter(script -> !script.versioned() || isBetween(script.version(), from, to))
                .toList();
    }

    private static boolean isBetween(
            @Nullable MigrationVersion version, @Nullable MigrationVersion from, @Nullable MigrationVersion to) {
        return version != null
                && (from == null || version.isNewerThan(from))
                && (to == null || !version.isNewerThan(to));
    }

    private static Resource[] resources(PathMatchingResourcePatternResolver resolver, String location) {
        try {
            return resolver.getResources("classpath*:" + location + "/**/*" + SUFFIX);
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to list the migrations of " + location, e);
        }
    }

    private static Optional<MigrationScript> read(String location, Resource resource) {
        String path = relativePath(location, resource);
        String filename = path.substring(path.lastIndexOf('/') + 1);
        String name = filename.substring(0, filename.length() - SUFFIX.length());
        int separator = name.indexOf(SEPARATOR);
        if (separator < 1) {
            return Optional.empty();
        }
        String prefixAndVersion = name.substring(0, separator);
        String description = name.substring(separator + SEPARATOR.length()).replace('_', ' ');
        if (REPEATABLE_PREFIX.equals(prefixAndVersion)) {
            return Optional.of(new MigrationScript(null, description, path, content(resource)));
        }
        if (!prefixAndVersion.startsWith(VERSIONED_PREFIX) || prefixAndVersion.length() == VERSIONED_PREFIX.length()) {
            return Optional.empty();
        }
        String version = prefixAndVersion.substring(VERSIONED_PREFIX.length()).replace('_', '.');
        return Optional.of(
                new MigrationScript(MigrationVersion.fromVersion(version), description, path, content(resource)));
    }

    private static String relativePath(String location, Resource resource) {
        try {
            return relativePath(location, resource.getURL().toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to locate the migration " + resource, e);
        }
    }

    /**
     * Chemin relatif à la location, comme Flyway le range dans la colonne {@code script} : ce qui suit la dernière
     * occurrence de la location dans l'URL, qu'elle désigne un fichier ou une entrée du jar exécutable
     * ({@code jar:nested:/app/ostore.jar/!BOOT-INF/classes/!/db/migration/oracle/V1__x.sql}).
     *
     * @param location location du classpath, sans préfixe ({@code db/migration/oracle})
     * @param url URL de la ressource
     * @return le chemin relatif ({@code V1__x.sql}, ou {@code sous/V1__x.sql} dans un sous-répertoire)
     */
    static String relativePath(String location, String url) {
        String marker = location + "/";
        return url.substring(url.lastIndexOf(marker) + marker.length());
    }

    private static String content(Resource resource) {
        try {
            String content = resource.getContentAsString(StandardCharsets.UTF_8);
            return content.startsWith(BYTE_ORDER_MARK) ? content.substring(1) : content;
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read the migration " + resource, e);
        }
    }
}
