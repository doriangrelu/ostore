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
package io.github.doriangrelu.ostore.application.result;

/** Résultat du déplacement d'un blob vers les réglages actuels de son bucket (ADR-0019 §3). */
public enum MigrationOutcome {
    /** Le blob a rejoint les réglages actuels ; l'ancien est planifié pour purge. */
    MOVED,
    /** Plus rien à faire : objet supprimé, remplacé ou déjà écrit sous les réglages actuels. */
    OBSOLETE,
    /** À reprendre plus tard : l'objet est engagé dans une transaction ouverte. */
    POSTPONED
}
