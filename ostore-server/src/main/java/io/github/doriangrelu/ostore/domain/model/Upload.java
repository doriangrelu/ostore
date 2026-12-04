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

import io.github.doriangrelu.ostore.domain.exception.UploadClosedException;
import io.github.doriangrelu.ostore.domain.model.vo.UploadStatus;
import io.github.doriangrelu.ostore.domain.util.Identifiers;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Envoi d'un contenu en plusieurs parties (ADR-0010) : les parties sont reçues dans le désordre, éventuellement en
 * parallèle et renvoyées, puis assemblées en un seul blob à la finalisation.
 *
 * <p>L'objet visé est enregistré dès le démarrage, en attente dans la transaction de l'envoi (ADR-0016) : sans
 * contenu tant que l'envoi est ouvert.
 *
 * @param id identifiant (UUID v7)
 * @param bucketId bucket de l'objet
 * @param objectId objet visé (identifiant public) : nouvel objet en attente, ou objet dont le contenu est remplacé
 * @param replaces vrai si l'envoi remplace le contenu d'un objet existant
 * @param transactionId transaction de l'envoi (interne, implicite ou rejointe)
 * @param autoCommit vrai si la finalisation valide elle-même la transaction (envoi sans en-tête transactionnel)
 * @param status statut de l'envoi
 * @param createdAt date de démarrage, à la microseconde
 */
public record Upload(
        UUID id,
        UUID bucketId,
        UUID objectId,
        boolean replaces,
        UUID transactionId,
        boolean autoCommit,
        UploadStatus status,
        Instant createdAt) {

    public Upload {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(bucketId, "bucketId");
        Objects.requireNonNull(objectId, "objectId");
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(status, "status");
        createdAt = Objects.requireNonNull(createdAt, "createdAt").truncatedTo(ChronoUnit.MICROS);
    }

    /** Nouvel envoi ouvert pour un nouvel objet, enregistré en attente dans la transaction donnée. */
    public static Upload startNew(UUID bucketId, UUID objectId, UUID transactionId, boolean autoCommit, Instant now) {
        return new Upload(
                Identifiers.newId(now), bucketId, objectId, false, transactionId, autoCommit, UploadStatus.OPEN, now);
    }

    /**
     * Nouvel envoi ouvert pour remplacer le contenu d'un objet existant, dont la version en attente est enregistrée
     * dans la transaction donnée.
     */
    public static Upload startReplacement(
            UUID bucketId, UUID objectId, UUID transactionId, boolean autoCommit, Instant now) {
        return new Upload(
                Identifiers.newId(now), bucketId, objectId, true, transactionId, autoCommit, UploadStatus.OPEN, now);
    }

    /**
     * Vérifie que l'envoi accepte encore une partie, sa finalisation ou son abandon.
     *
     * @throws UploadClosedException s'il est finalisé ou abandonné
     */
    public void ensureOpen() {
        if (status != UploadStatus.OPEN) {
            throw new UploadClosedException(id, status);
        }
    }
}
