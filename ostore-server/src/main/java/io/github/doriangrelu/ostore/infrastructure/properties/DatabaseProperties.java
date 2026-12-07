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
package io.github.doriangrelu.ostore.infrastructure.properties;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Options de déploiement du schéma, préfixe {@code ostore.database}.
 *
 * <p>Les noms de tablespace, du propriétaire et du compte applicatif sont injectés tels quels dans le DDL Oracle : ils
 * sont donc validés comme identifiants SQL simples, ce qui interdit toute injection.
 *
 * <p>Les placeholders Flyway ({@link #flywayPlaceholders()}) et les locations optionnelles Oracle
 * ({@link #optionalOracleLocations()}) ne sont construits qu'ici : la migration au démarrage et le rendu du SQL les
 * reprennent, pour résoudre les scripts de la même façon.
 *
 * @param tableTablespace tablespace des tables (Oracle), absent pour celui par défaut du schéma
 * @param indexTablespace tablespace des index (Oracle), absent pour celui par défaut du schéma
 * @param migrate {@code true} (défaut) : l'application migre le schéma au démarrage ; {@code false} : le schéma est
 *     appliqué à part, l'application le valide seulement et refuse de démarrer s'il est en retard ou divergent
 *     (ADR-0005)
 * @param oracle déploiement Oracle à deux comptes : droits et synonymes du compte applicatif (ADR-0005)
 */
@ConfigurationProperties("ostore.database")
public record DatabaseProperties(
        @Nullable String tableTablespace,
        @Nullable String indexTablespace,
        @DefaultValue("true") boolean migrate,
        @DefaultValue Oracle oracle) {

    /**
     * Location Flyway des migrations de l'application, un répertoire par SGBD ; Spring Boot remplace {@code {vendor}}
     * ({@code postgresql} ou {@code oracle}). Seule source de cette location : {@code spring.flyway.locations}
     * ({@code application.yml}) la reprend telle quelle, ce que vérifie un test.
     */
    public static final String MIGRATION_LOCATION = "classpath:db/migration/{vendor}";

    private static final String VENDOR = "{vendor}";

    private static final Pattern SQL_IDENTIFIER = Pattern.compile("[A-Za-z][A-Za-z0-9_$#]{0,127}");

    private static final String OPTIONAL_ORACLE_LOCATION = "classpath:db/optional/oracle/";

    private static final String HISTORY_TABLE = "OST_SCHEMA_HISTORY";

    public DatabaseProperties {
        tableTablespace = validate("table-tablespace", tableTablespace);
        indexTablespace = validate("index-tablespace", indexTablespace);
        oracle = Objects.requireNonNullElseGet(oracle, Oracle::disabled);
    }

    /** Clause {@code TABLESPACE xxx} à ajouter aux tables, ou chaîne vide. */
    public String tableTablespaceClause() {
        return clause(tableTablespace);
    }

    /** Clause {@code TABLESPACE xxx} à ajouter aux index, ou chaîne vide. */
    public String indexTablespaceClause() {
        return clause(indexTablespace);
    }

    /**
     * Placeholders des scripts OStore : les clauses de tablespace, toujours ; le propriétaire, le compte applicatif et
     * la forme des synonymes, quand les droits ou les synonymes Oracle sont demandés.
     *
     * <p>Un script ne choisit pas entre deux syntaxes : la différence entre synonyme privé et public est calculée ici.
     * {@code ostore_synonym_type} vaut le mot-clé SQL ({@code PUBLIC}, ou rien pour un synonyme privé) et
     * {@code ostore_synonym_prefix} le schéma qui reçoit un synonyme privé ({@code OSTORE_APP.}, ou rien).
     *
     * @return les placeholders, dans un ordre stable, non modifiables
     */
    public Map<String, String> flywayPlaceholders() {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("ostore_table_tablespace_clause", tableTablespaceClause());
        placeholders.put("ostore_index_tablespace_clause", indexTablespaceClause());
        if (oracle.enabled()) {
            String appUser = Objects.requireNonNull(oracle.appUser());
            boolean publicSynonyms = oracle.synonymType() == SynonymType.PUBLIC;
            placeholders.put("ostore_schema_owner", Objects.requireNonNull(oracle.schemaOwner()));
            placeholders.put("ostore_app_user", appUser);
            placeholders.put("ostore_synonym_type", publicSynonyms ? "PUBLIC" : "");
            placeholders.put("ostore_synonym_prefix", publicSynonyms ? "" : appUser + ".");
        }
        return Collections.unmodifiableMap(placeholders);
    }

    /**
     * Locations Flyway des scripts répétables Oracle demandés : droits, puis synonymes.
     *
     * @return {@code classpath:db/optional/oracle/grants} et {@code classpath:db/optional/oracle/synonyms}, selon
     *     {@code ostore.database.oracle.grants} et {@code ostore.database.oracle.synonyms}
     */
    public List<String> optionalOracleLocations() {
        List<String> locations = new ArrayList<>();
        if (oracle.grants()) {
            locations.add(OPTIONAL_ORACLE_LOCATION + "grants");
        }
        if (oracle.synonyms()) {
            locations.add(OPTIONAL_ORACLE_LOCATION + "synonyms");
        }
        return List.copyOf(locations);
    }

    /**
     * Location des migrations d'un SGBD, pour qui lit les scripts sans Spring Boot (rendu du SQL, tests).
     *
     * @param vendor {@code postgresql} ou {@code oracle}
     * @return {@link #MIGRATION_LOCATION} avec ce SGBD ({@code classpath:db/migration/oracle})
     */
    public static String migrationLocation(String vendor) {
        return MIGRATION_LOCATION.replace(VENDOR, vendor);
    }

    /**
     * Table d'historique de Flyway, préfixée comme les autres tables : Flyway met son nom entre guillemets, il est donc
     * écrit dans la casse native du SGBD pour que les DBA l'interrogent sans guillemets (ADR-0005).
     *
     * @param oracle {@code true} pour Oracle, {@code false} pour PostgreSQL
     * @return {@code OST_SCHEMA_HISTORY} pour Oracle, {@code ost_schema_history} pour PostgreSQL
     */
    public static String flywayHistoryTable(boolean oracle) {
        return oracle ? HISTORY_TABLE : HISTORY_TABLE.toLowerCase(Locale.ROOT);
    }

    /**
     * Schéma de Flyway sur Oracle, quand {@code spring.flyway.default-schema} ne le fixe pas : celui du propriétaire,
     * qui porte la table d'historique. Sinon Flyway la cherche dans le schéma courant de son compte ; avec le compte
     * applicatif et des synonymes publics, il ne la trouverait pas (il ne suit que les synonymes privés), et la
     * validation au démarrage conclurait à un schéma vide.
     *
     * @return le propriétaire en majuscules (identifiant validé, sans guillemets : Oracle le range ainsi et Flyway le
     *     cite tel quel), ou rien s'il n'est pas configuré
     */
    public Optional<String> oracleFlywaySchema() {
        return Optional.ofNullable(oracle.schemaOwner()).map(owner -> owner.toUpperCase(Locale.ROOT));
    }

    private static String clause(@Nullable String tablespace) {
        return Optional.ofNullable(tablespace).map("TABLESPACE "::concat).orElse("");
    }

    private static @Nullable String validate(String property, @Nullable String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return null;
        }
        if (!SQL_IDENTIFIER.matcher(identifier).matches()) {
            throw new IllegalArgumentException(
                    "ostore.database.%s is not a valid SQL identifier: %s".formatted(property, identifier));
        }
        return identifier;
    }

    /**
     * Déploiement Oracle à deux comptes, préfixe {@code ostore.database.oracle} (ADR-0005) : le propriétaire porte le
     * schéma et le migre, le compte applicatif (celui de la source de données) l'utilise.
     *
     * @param grants {@code true} : le propriétaire donne au compte applicatif la lecture et l'écriture de chaque table
     *     OStore, et la lecture de la table d'historique ({@code db/optional/oracle/grants})
     * @param synonyms {@code true} : le propriétaire crée un synonyme de chaque table OStore et de la table
     *     d'historique ({@code db/optional/oracle/synonyms})
     * @param schemaOwner propriétaire du schéma, exigé par {@code grants} ou {@code synonyms}
     * @param appUser compte applicatif, exigé par {@code grants} ou {@code synonyms}
     * @param synonymType {@code PRIVATE} (défaut) : synonymes dans le schéma du compte applicatif ; {@code PUBLIC} :
     *     synonymes publics
     */
    public record Oracle(
            boolean grants,
            boolean synonyms,
            @Nullable String schemaOwner,
            @Nullable String appUser,
            @DefaultValue("PRIVATE") SynonymType synonymType) {

        public Oracle {
            schemaOwner = validate("oracle.schema-owner", schemaOwner);
            appUser = validate("oracle.app-user", appUser);
            synonymType = Objects.requireNonNullElse(synonymType, SynonymType.PRIVATE);
            if (grants || synonyms) {
                require("oracle.schema-owner", schemaOwner);
                require("oracle.app-user", appUser);
            }
        }

        /** Ni droits ni synonymes : un seul compte, propriétaire du schéma. */
        public static Oracle disabled() {
            return new Oracle(false, false, null, null, SynonymType.PRIVATE);
        }

        /** Droits ou synonymes demandés. */
        public boolean enabled() {
            return grants || synonyms;
        }

        private static void require(String property, @Nullable String value) {
            if (value == null) {
                throw new IllegalArgumentException(
                        "ostore.database.%s is required by ostore.database.oracle.grants or .synonyms"
                                .formatted(property));
            }
        }
    }

    /** Portée des synonymes Oracle. */
    public enum SynonymType {
        /** Synonymes dans le schéma du compte applicatif (privilège {@code CREATE ANY SYNONYM} du propriétaire). */
        PRIVATE,
        /** Synonymes publics (privilèges {@code CREATE PUBLIC SYNONYM} et {@code DROP PUBLIC SYNONYM}). */
        PUBLIC
    }
}
