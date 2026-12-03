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
package io.github.doriangrelu.ostore.domain.model;

/** Sort des blobs existants quand les réglages de stockage d'un bucket changent (ADR-0019 §3). */
public enum StorageMigrationMode {
    /** Seuls les blobs écrits ensuite suivent les nouveaux réglages. */
    NEW_BLOBS_ONLY,
    /** Une tâche de fond déplace tous les blobs écrits sous des réglages antérieurs. */
    FULL,
    /** Un blob écrit sous des réglages antérieurs est déplacé après avoir été lu. */
    ON_ACCESS
}
