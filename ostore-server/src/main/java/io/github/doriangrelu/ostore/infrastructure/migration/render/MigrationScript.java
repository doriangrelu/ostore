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

import org.flywaydb.core.api.MigrationVersion;
import org.jspecify.annotations.Nullable;

/**
 * Script de migration SQL lu comme Flyway le lit.
 *
 * @param version version ({@code V<version>__<description>.sql}), {@code null} pour un répétable
 *     ({@code R__<description>.sql})
 * @param description description tirée du nom, {@code _} remplacés par des espaces
 * @param script chemin relatif à la location, colonne {@code script} de l'historique
 * @param content texte du script, sans marque d'ordre des octets, placeholders non résolus
 */
record MigrationScript(@Nullable MigrationVersion version, String description, String script, String content) {

    /** Script versionné, appliqué une fois ; sinon répétable. */
    boolean versioned() {
        return version != null;
    }
}
