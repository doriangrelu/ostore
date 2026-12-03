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
package io.github.doriangrelu.ostore.application.port.in;

import io.github.doriangrelu.ostore.application.result.MigrationOutcome;
import java.util.UUID;

/** Déplacement d'un blob vers les réglages de stockage actuels de son bucket (ADR-0019 §3). */
public interface BlobMigrationUseCases {

    /**
     * Déplace le blob de l'objet s'il a été écrit sous des réglages antérieurs : copie vers un blob neuf, mise à jour
     * de l'objet si son contenu n'a pas changé entre-temps, ancien blob planifié pour purge.
     */
    MigrationOutcome migrate(UUID objectId);
}
