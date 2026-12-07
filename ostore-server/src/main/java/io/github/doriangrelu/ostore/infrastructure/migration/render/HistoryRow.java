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

import org.jspecify.annotations.Nullable;

/**
 * Ligne de la table d'historique de Flyway pour un script, telle que Flyway l'écrit : description et script abrégés
 * aux tailles des colonnes, comme le fait Flyway.
 *
 * @param version version du script, {@code null} pour un répétable
 * @param description description tirée du nom du fichier
 * @param script chemin du script relatif à sa location
 * @param checksum somme de contrôle calculée par Flyway
 */
record HistoryRow(@Nullable String version, String description, String script, int checksum) {

    private static final int DESCRIPTION_LENGTH = 200;

    private static final int SCRIPT_LENGTH = 1000;

    private static final String ELLIPSIS = "...";

    HistoryRow {
        if (description.length() > DESCRIPTION_LENGTH) {
            description = description.substring(0, DESCRIPTION_LENGTH - ELLIPSIS.length()) + ELLIPSIS;
        }
        if (script.length() > SCRIPT_LENGTH) {
            script = ELLIPSIS + script.substring(ELLIPSIS.length(), SCRIPT_LENGTH);
        }
    }
}
