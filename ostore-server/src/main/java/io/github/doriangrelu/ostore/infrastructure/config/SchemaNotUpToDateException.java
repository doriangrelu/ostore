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

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Le schéma appliqué à part n'est pas celui qu'attend l'application ({@code ostore.database.migrate=false},
 * ADR-0005) : elle refuse de démarrer plutôt que de tourner sur un schéma en retard ou divergent.
 */
public class SchemaNotUpToDateException extends RuntimeException {

    private final String expectedVersion;

    private final @Nullable String foundVersion;

    private final List<String> pendingOrDivergentScripts;

    /**
     * @param expectedVersion version de la dernière migration embarquée
     * @param foundVersion version actuelle du schéma, absente si aucune migration n'est appliquée
     * @param pendingOrDivergentScripts scripts en attente ou dont l'historique diverge
     */
    public SchemaNotUpToDateException(
            String expectedVersion, @Nullable String foundVersion, List<String> pendingOrDivergentScripts) {
        this(expectedVersion, foundVersion, pendingOrDivergentScripts, null);
    }

    /**
     * @param expectedVersion version de la dernière migration embarquée
     * @param foundVersion version actuelle du schéma, absente si aucune migration n'est appliquée
     * @param pendingOrDivergentScripts scripts en attente ou dont l'historique diverge
     * @param diagnosis diagnostic de Flyway (raison des divergences), ajouté au message s'il est présent
     */
    public SchemaNotUpToDateException(
            String expectedVersion,
            @Nullable String foundVersion,
            List<String> pendingOrDivergentScripts,
            @Nullable String diagnosis) {
        super(("Database schema is not up to date: expected version %s, found %s%s."
                        + " Apply the SQL rendered by \"render-sql\" or set ostore.database.migrate=true.%s")
                .formatted(
                        expectedVersion,
                        foundVersion == null ? "none" : foundVersion,
                        scripts(pendingOrDivergentScripts),
                        diagnosis == null ? "" : " Flyway: " + diagnosis));
        this.expectedVersion = expectedVersion;
        this.foundVersion = foundVersion;
        this.pendingOrDivergentScripts = List.copyOf(pendingOrDivergentScripts);
    }

    /** Version de la dernière migration embarquée. */
    public String expectedVersion() {
        return expectedVersion;
    }

    /** Version actuelle du schéma, absente si aucune migration n'est appliquée. */
    public @Nullable String foundVersion() {
        return foundVersion;
    }

    /** Scripts en attente ou dont l'historique diverge. */
    public List<String> pendingOrDivergentScripts() {
        return pendingOrDivergentScripts;
    }

    /**
     * Liste des scripts pour le message, omise sans script : une erreur générale de la validation (droit manquant sur
     * la table d'historique…) n'en nomme aucun, le diagnostic de Flyway l'explique.
     */
    private static String scripts(List<String> pendingOrDivergentScripts) {
        return pendingOrDivergentScripts.isEmpty()
                ? ""
                : "; pending or divergent: " + String.join(", ", pendingOrDivergentScripts);
    }
}
