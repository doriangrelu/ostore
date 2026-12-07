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
package io.github.doriangrelu.ostore.infrastructure.config;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.CoreErrorCode;
import org.flywaydb.core.api.ErrorCode;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.output.ValidateOutput;
import org.flywaydb.core.api.output.ValidateResult;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;

/**
 * Schéma appliqué à part ({@code ostore.database.migrate=false}, ADR-0005) : au démarrage, Flyway valide le schéma
 * au lieu de le migrer, et l'application refuse de démarrer s'il est en retard ou divergent.
 *
 * <p>La validation suit les motifs d'exclusion configurés ({@code spring.flyway.ignore-migration-patterns}, par défaut
 * {@code *:future} de Flyway) : une migration en attente ou divergente refuse le démarrage, un schéma plus récent que
 * l'application est toléré, comme en migration au démarrage (retour arrière du jar, montée de version progressive).
 * Elle ne crée rien : sur une base vide, pas même la table d'historique. Elle se fait avec le compte de Flyway :
 * {@code spring.flyway.user} s'il est fourni, sinon celui de la source de données.
 */
final class SchemaValidationStrategy implements FlywayMigrationStrategy {

    private static final Logger LOG = LoggerFactory.getLogger(SchemaValidationStrategy.class);

    /** Erreurs de validation d'une migration seulement en attente. */
    private static final Set<ErrorCode> NOT_APPLIED = Set.of(
            CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED,
            CoreErrorCode.RESOLVED_REPEATABLE_MIGRATION_NOT_APPLIED);

    @Override
    public void migrate(Flyway flyway) {
        ValidateResult result = flyway.validateWithResult();
        if (result.validationSuccessful) {
            LOG.info("Database schema is up to date, validated without migrating (ostore.database.migrate=false)");
            return;
        }

        MigrationInfoService info = flyway.info();
        MigrationInfo[] migrations = info.all();
        throw new SchemaNotUpToDateException(
                expectedVersion(migrations),
                versionOf(info.current()),
                result.invalidMigrations.stream()
                        .map(invalid -> scriptOf(invalid, migrations))
                        .toList(),
                diagnosis(result));
    }

    /**
     * Diagnostic de Flyway : la raison de chaque divergence (somme de contrôle, description, échec…), ou l'erreur
     * générale. Les migrations simplement en attente n'y figurent pas : la liste des scripts les nomme déjà.
     */
    private static @Nullable String diagnosis(ValidateResult result) {
        List<String> reasons = result.invalidMigrations.stream()
                .map(invalid -> invalid.errorDetails)
                .filter(details -> details != null && !NOT_APPLIED.contains(details.errorCode))
                .map(details -> details.errorMessage)
                .toList();
        if (!reasons.isEmpty()) {
            return String.join("; ", reasons);
        }
        return result.invalidMigrations.isEmpty() && result.errorDetails != null
                ? result.errorDetails.errorMessage
                : null;
    }

    /** Version de la dernière migration embarquée. */
    private static String expectedVersion(MigrationInfo[] migrations) {
        return Arrays.stream(migrations)
                .filter(migration ->
                        migration.isVersioned() && migration.getState().isResolved())
                .map(MigrationInfo::getVersion)
                .max(Comparator.naturalOrder())
                .map(MigrationVersion::getVersion)
                .orElse("none");
    }

    private static @Nullable String versionOf(@Nullable MigrationInfo migration) {
        return Optional.ofNullable(migration)
                .map(MigrationInfo::getVersion)
                .map(MigrationVersion::getVersion)
                .orElse(null);
    }

    /** Nom du script d'une migration refusée par la validation, retrouvé par sa version et sa description. */
    private static String scriptOf(ValidateOutput invalid, MigrationInfo[] migrations) {
        return Arrays.stream(migrations)
                .filter(migration -> Objects.equals(Objects.toString(versionOf(migration), ""), invalid.version)
                        && Objects.equals(migration.getDescription(), invalid.description))
                .map(MigrationInfo::getScript)
                .findFirst()
                .orElse(invalid.description);
    }
}
