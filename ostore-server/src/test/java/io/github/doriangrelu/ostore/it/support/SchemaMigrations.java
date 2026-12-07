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

import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;

/**
 * Flyway seul, configuré comme l'application le configure (ADR-0005), pour préparer une base hors de l'application :
 * même location {@code db/migration/{vendor}} (plus, pour Oracle, les locations des droits et des synonymes demandés),
 * mêmes placeholders ({@link DatabaseProperties#flywayPlaceholders()}), même table d'historique dans la casse
 * native du SGBD ({@code OST_SCHEMA_HISTORY} pour Oracle, {@code ost_schema_history} pour PostgreSQL).
 *
 * <p>Sert aux TI qui démarrent l'application sur un schéma appliqué à part ({@code ostore.database.migrate=false}) :
 *
 * <pre>{@code
 * SchemaMigrations.migrate(dataSource);                  // schéma à jour
 * SchemaMigrations.migrate(dataSource, "1.7.0.006");     // schéma en retard
 * SchemaMigrations.configure(dataSource).target("1.8.0") // réglage supplémentaire, puis .load().migrate()
 * }</pre>
 */
public final class SchemaMigrations {

    /** Nom de la table d'historique, avant mise dans la casse native du SGBD. */
    private static final String HISTORY_TABLE = "OST_SCHEMA_HISTORY";

    private SchemaMigrations() {}

    /**
     * Configuration de l'application, tablespaces par défaut du schéma.
     *
     * @param dataSource base à préparer (PostgreSQL ou Oracle)
     * @return la configuration, à compléter puis à charger ({@code load()})
     */
    public static FluentConfiguration configure(DataSource dataSource) {
        return configure(dataSource, new DatabaseProperties(null, null, true, null));
    }

    /**
     * Configuration de l'application avec les options de déploiement données (tablespaces, droits et synonymes Oracle).
     *
     * @param dataSource base à préparer (PostgreSQL ou Oracle)
     * @param database options de déploiement du schéma, dont les tablespaces
     * @return la configuration, à compléter puis à charger ({@code load()})
     */
    public static FluentConfiguration configure(DataSource dataSource, DatabaseProperties database) {
        boolean oracle = isOracle(dataSource);
        List<String> locations = new ArrayList<>();
        locations.add("classpath:db/migration/" + (oracle ? "oracle" : "postgresql"));
        if (oracle) {
            locations.addAll(database.optionalOracleLocations());
        }
        FluentConfiguration configuration = Flyway.configure()
                .dataSource(dataSource)
                .locations(locations.toArray(String[]::new))
                .placeholders(database.flywayPlaceholders())
                .table(historyTable(dataSource));
        String owner = database.oracle().schemaOwner();
        return oracle && owner != null ? configuration.defaultSchema(owner.toUpperCase(Locale.ROOT)) : configuration;
    }

    /**
     * Applique toutes les migrations embarquées.
     *
     * @param dataSource base à migrer
     */
    public static void migrate(DataSource dataSource) {
        configure(dataSource).load().migrate();
    }

    /**
     * Applique les migrations embarquées jusqu'à la version donnée, incluse.
     *
     * @param dataSource base à migrer
     * @param targetVersion dernière version à appliquer (ex. {@code 1.7.0.006})
     */
    public static void migrate(DataSource dataSource, String targetVersion) {
        configure(dataSource).target(targetVersion).load().migrate();
    }

    /**
     * Nom de la table d'historique dans la casse native du SGBD, tel que l'application le donne à Flyway.
     *
     * @param dataSource base visée
     * @return {@code OST_SCHEMA_HISTORY} pour Oracle, {@code ost_schema_history} sinon
     */
    public static String historyTable(DataSource dataSource) {
        return isOracle(dataSource) ? HISTORY_TABLE : HISTORY_TABLE.toLowerCase(Locale.ROOT);
    }

    private static boolean isOracle(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            return product.toLowerCase(Locale.ROOT).contains("oracle");
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to detect the database vendor", e);
        }
    }
}
