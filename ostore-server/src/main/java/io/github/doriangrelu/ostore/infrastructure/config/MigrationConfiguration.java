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

import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import java.sql.DatabaseMetaData;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.support.JdbcUtils;

/**
 * Configuration de Flyway pour les scripts OStore (ADR-0005).
 *
 * <ul>
 *   <li>Placeholders de tablespace : ils contiennent la clause complète ({@code TABLESPACE xxx}) et valent
 *       une chaîne vide par défaut, donc les scripts restent valides sans tablespace dédié. Les scripts
 *       PostgreSQL ne les utilisent pas.
 *   <li>Table d'historique préfixée comme les autres ({@code OST_SCHEMA_HISTORY}). Flyway met ce nom entre
 *       guillemets : il est donc écrit dans la casse native du SGBD (majuscules pour Oracle, minuscules
 *       pour PostgreSQL), afin que les DBA puissent l'interroger sans guillemets.
 *   <li>Déploiement Oracle à deux comptes ({@code ostore.database.oracle.*}) : les scripts répétables des droits et
 *       des synonymes du compte applicatif ({@code db/optional/oracle/grants}, {@code db/optional/oracle/synonyms})
 *       s'ajoutent aux locations, avec leurs placeholders ({@link DatabaseProperties#flywayPlaceholders()}) ; demandés
 *       sur un autre SGBD, l'application refuse de démarrer. Flyway travaille alors dans le schéma du propriétaire, sauf
 *       {@code spring.flyway.default-schema} explicite.
 *   <li>Schéma appliqué à part ({@code ostore.database.migrate=false}) : validé au démarrage, jamais migré
 *       ({@link SchemaValidationStrategy}).
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DatabaseProperties.class)
class MigrationConfiguration {

    private static final String HISTORY_TABLE = "OST_SCHEMA_HISTORY";

    @Bean
    FlywayConfigurationCustomizer ostoreFlywayConventions(DatabaseProperties database) {
        return flyway -> {
            boolean oracle = isOracle(flyway.getDataSource());
            Map<String, String> placeholders = new HashMap<>(flyway.getPlaceholders());
            placeholders.putAll(database.flywayPlaceholders());
            flyway.placeholders(placeholders);
            flyway.locations(locations(flyway, database, oracle));
            flyway.table(oracle ? HISTORY_TABLE : HISTORY_TABLE.toLowerCase(Locale.ROOT));
            ownerSchema(flyway, database, oracle).ifPresent(flyway::defaultSchema);
        };
    }

    /**
     * Schéma de Flyway quand le propriétaire est connu et que {@code spring.flyway.default-schema} ne le fixe pas : celui
     * du propriétaire, qui porte la table d'historique. Sinon Flyway la cherche dans le schéma courant de son compte ;
     * avec le compte applicatif et des synonymes publics, il ne la trouverait pas (il ne suit que les synonymes
     * privés), et la validation au démarrage conclurait à un schéma vide.
     */
    private static Optional<String> ownerSchema(
            FluentConfiguration flyway, DatabaseProperties database, boolean oracle) {
        if (!oracle || flyway.getDefaultSchema() != null) {
            return Optional.empty();
        }
        // Identifiant validé, sans guillemets : Oracle le range en majuscules, Flyway le cite tel quel
        return Optional.ofNullable(database.oracle().schemaOwner()).map(owner -> owner.toUpperCase(Locale.ROOT));
    }

    /** Locations configurées, plus celles des droits et des synonymes demandés (Oracle seulement). */
    private static String[] locations(FluentConfiguration flyway, DatabaseProperties database, boolean oracle) {
        List<String> optional = database.optionalOracleLocations();
        if (!optional.isEmpty() && !oracle) {
            throw new IllegalStateException(
                    "ostore.database.oracle.grants and ostore.database.oracle.synonyms apply to Oracle only");
        }
        return Stream.concat(Arrays.stream(flyway.getLocations()).map(Location::getDescriptor), optional.stream())
                .toArray(String[]::new);
    }

    /**
     * Migration au démarrage par défaut ; validation seule quand le schéma est appliqué à part
     * ({@code ostore.database.migrate=false}).
     */
    @Bean
    FlywayMigrationStrategy ostoreMigrationStrategy(DatabaseProperties database) {
        return database.migrate() ? Flyway::migrate : new SchemaValidationStrategy();
    }

    private static boolean isOracle(DataSource dataSource) {
        try {
            String product = JdbcUtils.extractDatabaseMetaData(dataSource, DatabaseMetaData::getDatabaseProductName);
            return product.toLowerCase(Locale.ROOT).contains("oracle");
        } catch (Exception e) {
            throw new IllegalStateException("Unable to detect the database vendor for migrations", e);
        }
    }
}
