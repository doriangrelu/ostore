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
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * État d'un envoi en plusieurs parties.
 *
 * @param uploadId identifiant de l'envoi, qui le désigne dans les appels suivants
 * @param objectId identifiant de l'objet, enregistré en attente dès le démarrage
 * @param transactionId transaction de l'envoi (interne sans en-tête transactionnel, sinon celle du client)
 * @param expiresAt échéance de la transaction : l'envoi doit être finalisé avant
 * @param minPartSize taille minimale de chaque partie sauf la dernière, en octets
 * @param status statut de l'envoi
 * @param parts parties reçues, par numéro croissant
 */
@Schema(description = "Upload in parts")
public record UploadResponse(
        @Schema(description = "Upload identifier, used by the following calls")
        UUID uploadId,

        @Schema(description = "Identifier of the object, recorded as PENDING from the start")
        UUID objectId,

        @Schema(description = "Transaction of the upload: internal without transaction header, or the client's one")
        UUID transactionId,

        @Schema(description = "Deadline of the transaction: complete the upload before it")
        Instant expiresAt,

        @Schema(description = "Minimum size in bytes of every part but the last")
        long minPartSize,

        @Schema(description = "Upload status") UploadStatus status,

        @Schema(description = "Received parts, by increasing number")
        List<PartResponse> parts) {

    public UploadResponse {
        parts = List.copyOf(parts);
    }
}
