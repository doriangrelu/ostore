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
package io.github.doriangrelu.ostore.domain.model.vo;

/** Statut d'un envoi en plusieurs parties (ADR-0010). */
public enum UploadStatus {
    /** Ouvert : accepte des parties, puis la finalisation ou l'abandon. */
    OPEN,
    /** Finalisé : les parties sont assemblées dans le contenu de l'objet. */
    COMPLETED,
    /** Abandonné : l'objet en attente est retiré, les parties purgées. */
    ABORTED
}
