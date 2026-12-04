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
package io.github.doriangrelu.ostore.contract.api;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.contract.constant.OStoreHeaders;
import io.github.doriangrelu.ostore.contract.dto.CompleteUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.ObjectResponse;
import io.github.doriangrelu.ostore.contract.dto.PartResponse;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.UploadResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Ressource REST des envois en plusieurs parties (ADR-0010).
 *
 * <p>Un client découpe un gros fichier, en envoie les parties dans n'importe quel ordre, en parallèle, et renvoie
 * celles qui ont échoué, puis finalise : les parties sont assemblées en un seul contenu, celui d'un objet ordinaire.
 * L'objet est enregistré en attente dès le démarrage ({@code objectId}). Sans en-tête transactionnel, la finalisation
 * le rend actif ; avec {@code X-OStore-Transaction-Id} ou {@code X-OStore-Pending-Ttl}, il attend le commit de la
 * transaction (ADR-0016). Les contenus transitent en flux, comme pour un dépôt simple.
 */
@Tag(name = "Uploads", description = "Objects uploaded in parts, assembled on completion")
// Identifiants d'opération explicites : les noms de méthode get, start… existent dans d'autres ressources, et springdoc
// renommerait sinon des opérations existantes (get → get_1…), donc les méthodes des clients générés.
public interface UploadApi {

    /** Démarre l'envoi en plusieurs parties d'un nouvel objet. */
    @Operation(
            operationId = "startUpload",
            summary = "Start an upload in parts of a new object",
            description = "The object is recorded as PENDING at once. Without transaction header, the upload has its "
                    + "own transaction, committed on completion.")
    @ApiResponse(responseCode = "201", description = "Upload started")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_OBJECT_NAME, INVALID_METADATA, INVALID_CONTENT_TYPE, INVALID_TTL,"
                    + " CONFLICTING_TRANSACTION_HEADERS")
    @ApiResponse(responseCode = "404", description = "BUCKET_NOT_FOUND, TRANSACTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TRANSACTION_CLOSED")
    @ApiResponse(responseCode = "501", description = "MULTIPART_DISABLED")
    @PostMapping(path = ApiPaths.BUCKET_UPLOADS, consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    UploadResponse start(
            @PathVariable("bucket") String bucket,
            @Parameter(description = "Join this open transaction (object stays PENDING until commit)")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId,
            @Parameter(description = "Create a transaction for this upload only, with this ISO-8601 lifetime")
                    @RequestHeader(value = OStoreHeaders.PENDING_TTL, required = false)
                    @Nullable
                    String pendingTtl,
            @Valid @RequestBody StartUploadRequest request);

    /**
     * Démarre l'envoi en plusieurs parties d'un nouveau contenu pour un objet existant. La version en attente est
     * enregistrée tout de suite et verrouille l'objet (ADR-0016) : jusqu'à la fin de l'envoi, la lecture sans en-tête
     * sert le contenu actuel, et un autre remplacement est refusé. Un nom omis garde le nom actuel ; les métadonnées
     * sont remplacées par celles envoyées (omises : l'objet n'en a plus), comme pour un remplacement simple.
     */
    @Operation(
            operationId = "startReplacementUpload",
            summary = "Start an upload in parts replacing the content of an object",
            description = "The pending version is recorded at once and locks the object: until completion, reads "
                    + "without transaction header return the current content. Without transaction header, the "
                    + "upload has its own transaction, committed on completion. A name left out keeps the current "
                    + "name; metadata are replaced by those sent (left out: the object has none).")
    @ApiResponse(responseCode = "201", description = "Upload started")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_OBJECT_NAME, INVALID_METADATA, INVALID_CONTENT_TYPE, INVALID_TTL,"
                    + " CONFLICTING_TRANSACTION_HEADERS")
    @ApiResponse(responseCode = "404", description = "OBJECT_NOT_FOUND, TRANSACTION_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "OBJECT_LOCKED (another pending replacement, or a pending object of another transaction),"
                    + " UPLOAD_IN_PROGRESS, TRANSACTION_CLOSED")
    @ApiResponse(responseCode = "501", description = "MULTIPART_DISABLED")
    @PostMapping(path = ApiPaths.OBJECT_UPLOADS, consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    UploadResponse startReplacement(
            @PathVariable("id") UUID id,
            @Parameter(description = "Join this open transaction (new content stays pending until commit)")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId,
            @Parameter(description = "Create a transaction for this upload only, with this ISO-8601 lifetime")
                    @RequestHeader(value = OStoreHeaders.PENDING_TTL, required = false)
                    @Nullable
                    String pendingTtl,
            @Valid @RequestBody StartUploadRequest request);

    /** Envoie une partie, en flux ; un numéro déjà reçu est remplacé. */
    @Operation(
            operationId = "putUploadPart",
            summary = "Send a part (a number already received is replaced)",
            description = "The body is streamed. Content-Length is required and checked.",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content =
                                    @Content(
                                            mediaType = "application/octet-stream",
                                            schema = @Schema(type = "string", format = "binary"))))
    @ApiResponse(responseCode = "200", description = "Part received, ETag returned")
    @ApiResponse(responseCode = "400", description = "INVALID_PART_NUMBER, CONTENT_LENGTH_MISMATCH")
    @ApiResponse(responseCode = "404", description = "UPLOAD_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "UPLOAD_CLOSED")
    @ApiResponse(
            responseCode = "413",
            description = "OBJECT_TOO_LARGE (the part, or the parts received with it, over the maximum size)."
                    + " Refused before reading the body")
    @ApiResponse(responseCode = "501", description = "MULTIPART_DISABLED")
    @PutMapping(path = ApiPaths.UPLOAD_PART, produces = APPLICATION_JSON_VALUE)
    PartResponse putPart(
            @PathVariable("uploadId") UUID uploadId,
            @PathVariable("partNumber") int partNumber,
            @RequestHeader(HttpHeaders.CONTENT_LENGTH) long contentLength,
            @RequestBody InputStreamResource content);

    /** État de l'envoi et parties reçues : un client qui reprend n'envoie que les parties manquantes. */
    @Operation(operationId = "getUpload", summary = "Get an upload and its received parts")
    @ApiResponse(responseCode = "200", description = "Upload")
    @ApiResponse(responseCode = "404", description = "UPLOAD_NOT_FOUND")
    @ApiResponse(responseCode = "501", description = "MULTIPART_DISABLED")
    @GetMapping(path = ApiPaths.UPLOAD, produces = APPLICATION_JSON_VALUE)
    UploadResponse get(@PathVariable("uploadId") UUID uploadId);

    /**
     * Finalise l'envoi : les parties listées sont assemblées, dans l'ordre, en un seul contenu ; les autres sont
     * purgées. Synchrone : la réponse arrive une fois l'assemblage fini.
     */
    @Operation(
            operationId = "completeUpload",
            summary = "Complete an upload: assemble the listed parts into the object content",
            description = "Synchronous. The ETag of the object is the MD5 of the concatenated binary MD5 of the "
                    + "parts, followed by -N. Without transaction header at start, the object is ACTIVE.")
    @ApiResponse(responseCode = "201", description = "Object assembled")
    @ApiResponse(responseCode = "400", description = "INVALID_PART_LIST, PART_TOO_SMALL")
    @ApiResponse(responseCode = "404", description = "UPLOAD_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "UPLOAD_CLOSED")
    @ApiResponse(responseCode = "413", description = "OBJECT_TOO_LARGE (sum of the parts over the maximum size)")
    @ApiResponse(responseCode = "501", description = "MULTIPART_DISABLED")
    @PostMapping(path = ApiPaths.UPLOAD_COMPLETE, consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ObjectResponse complete(@PathVariable("uploadId") UUID uploadId, @Valid @RequestBody CompleteUploadRequest request);

    /** Abandonne l'envoi : ses parties sont purgées et l'objet en attente retiré. */
    @Operation(
            operationId = "abortUpload",
            summary = "Abort an upload (idempotent)",
            description = "Parts are discarded and the pending object removed. Without transaction header at start,"
                    + " the internal transaction is rolled back; with X-OStore-Pending-Ttl or X-OStore-Transaction-Id,"
                    + " the transaction stays open. Aborting again is a no-op (204).")
    @ApiResponse(responseCode = "204", description = "Upload aborted")
    @ApiResponse(responseCode = "404", description = "UPLOAD_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "UPLOAD_CLOSED (completed)")
    @ApiResponse(responseCode = "501", description = "MULTIPART_DISABLED")
    @DeleteMapping(ApiPaths.UPLOAD)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void abort(@PathVariable("uploadId") UUID uploadId);
}
