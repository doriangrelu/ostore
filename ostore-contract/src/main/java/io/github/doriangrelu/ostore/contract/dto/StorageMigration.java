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
package io.github.doriangrelu.ostore.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Sort des blobs existants quand les réglages de stockage d'un bucket changent (ADR-0019 §3). */
@Schema(description = "What happens to existing blobs when the storage settings change")
public enum StorageMigration {
    /** Seuls les blobs écrits ensuite suivent les nouveaux réglages ; l'existant reste en place. */
    NEW_BLOBS_ONLY,

    /**
     * Une tâche de fond déplace tous les blobs actifs écrits sous des réglages antérieurs ; un objet en attente
     * l'est après la validation de sa transaction.
     */
    FULL,

    /**
     * Un blob écrit sous des réglages antérieurs est mis en file quand son objet est lu, puis déplacé par la tâche
     * de fond ; les objets jamais lus restent en place. Cette migration ne se termine pas.
     */
    ON_ACCESS
}
