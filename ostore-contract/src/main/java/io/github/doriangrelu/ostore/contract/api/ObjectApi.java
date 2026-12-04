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
import io.github.doriangrelu.ostore.contract.dto.CopyObjectRequest;
import io.github.doriangrelu.ostore.contract.dto.ObjectListResponse;
import io.github.doriangrelu.ostore.contract.dto.ObjectResponse;
import io.github.doriangrelu.ostore.contract.dto.ObjectStorageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Ressource REST des objets (ADR-0015).
 *
 * <p>Un objet est désigné <b>uniquement par son identifiant</b> ({@code id}, UUID), renvoyé au dépôt. Son nom
 * est libre, optionnel et non unique : il sert au filtrage des listes et au téléchargement. Les contenus
 * transitent <b>en flux</b>, jamais chargés en mémoire ; le corps d'un dépôt est un {@link InputStreamResource}
 * (déclaré {@link Resource}, Spring le lirait entièrement en mémoire).
 */
@Tag(name = "Objects", description = "Binary objects, addressed by their identifier")
public interface ObjectApi {

    /** Dépose un nouvel objet dans un bucket. */
    @Operation(
            summary = "Upload a new object",
            description = "The body is streamed. Content-Length is required and checked. User metadata are sent as"
                    + " repeated X-OStore-Meta: name=value headers (percent-encoded values).",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content =
                                    @Content(
                                            mediaType = "application/octet-stream",
                                            schema = @Schema(type = "string", format = "binary"))))
    @ApiResponse(responseCode = "201", description = "Object stored, identifier returned")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_OBJECT_NAME, INVALID_METADATA, INVALID_CONTENT_TYPE, CONTENT_LENGTH_MISMATCH,"
                    + " INVALID_TTL, CONFLICTING_TRANSACTION_HEADERS")
    @ApiResponse(responseCode = "404", description = "BUCKET_NOT_FOUND, TRANSACTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TRANSACTION_CLOSED")
    @ApiResponse(
            responseCode = "413",
            description = "OBJECT_TOO_LARGE (Content-Length over the maximum size). Refused before reading the "
                    + "body: for a large upload the server may close the connection, so check the size first")
    @PostMapping(path = ApiPaths.BUCKET_OBJECTS, produces = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ObjectResponse create(
            @PathVariable("bucket") String bucket,
            @Parameter(description = "Free, optional name (e.g. file name)")
                    @RequestParam(value = "name", required = false)
                    @Nullable
                    String name,
            @RequestHeader(HttpHeaders.CONTENT_LENGTH) long contentLength,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) @Nullable String contentType,
            @Parameter(description = "User metadata, name=value (percent-encoded value), repeatable")
                    @RequestHeader(value = OStoreHeaders.META, required = false)
                    @Nullable
                    List<String> metadata,
            @Parameter(description = "Join this open transaction (object stays PENDING until commit)")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId,
            @Parameter(description = "Create a transaction for this write only, with this ISO-8601 lifetime")
                    @RequestHeader(value = OStoreHeaders.PENDING_TTL, required = false)
                    @Nullable
                    String pendingTtl,
            @RequestBody InputStreamResource content);

    /** Liste les objets d'un bucket, par ordre de création. */
    @Operation(summary = "List the objects of a bucket, in creation order, optionally filtered by name prefix")
    @ApiResponse(responseCode = "200", description = "Page of objects")
    @ApiResponse(responseCode = "400", description = "INVALID_CONTINUATION_TOKEN")
    @ApiResponse(responseCode = "404", description = "BUCKET_NOT_FOUND")
    @GetMapping(path = ApiPaths.BUCKET_OBJECTS, produces = APPLICATION_JSON_VALUE)
    ObjectListResponse list(
            @PathVariable("bucket") String bucket,
            @Parameter(description = "Name prefix") @RequestParam(value = "namePrefix", required = false) @Nullable
                    String namePrefix,
            @Parameter(description = "Page size (1-1000)")
                    @RequestParam(value = "limit", defaultValue = "1000")
                    @Min(1)
                    @Max(1000)
                    int limit,
            @Parameter(description = "Token returned by the previous page")
                    @RequestParam(value = "continuationToken", required = false)
                    @Nullable
                    String continuationToken);

    /** Lit les métadonnées d'un objet. */
    @Operation(summary = "Get an object metadata")
    @ApiResponse(responseCode = "200", description = "Object metadata")
    @ApiResponse(responseCode = "404", description = "OBJECT_NOT_FOUND")
    @GetMapping(path = ApiPaths.OBJECT, produces = APPLICATION_JSON_VALUE)
    ObjectResponse metadata(
            @PathVariable("id") UUID id,
            @Parameter(description = "Read the pending version written in this transaction, if any")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId);

    /**
     * Indique où est rangé le blob d'un objet : driver, chemin enregistré, adresse sur le support et révisions
     * (ADR-0019 §1). Pour le diagnostic ; jamais de secret.
     */
    @Operation(summary = "Get where the blob of an object is stored (driver, path, address, revisions)")
    @ApiResponse(responseCode = "200", description = "Blob location")
    @ApiResponse(responseCode = "404", description = "OBJECT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "UPLOAD_IN_PROGRESS (pending object still uploaded in parts)")
    @GetMapping(path = ApiPaths.OBJECT_STORAGE, produces = APPLICATION_JSON_VALUE)
    ObjectStorageResponse storage(
            @PathVariable("id") UUID id,
            @Parameter(description = "Locate the pending version written in this transaction, if any")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId);

    /**
     * Lit le contenu d'un objet, entier ou partiel ({@code Range}). Le contenu est toujours proposé au téléchargement
     * ({@code Content-Disposition: attachment}, nom de l'objet ou à défaut son identifiant), avec {@code nosniff} et
     * une CSP {@code sandbox} : un navigateur ne l'affiche jamais (ADR-0015 §3).
     */
    @Operation(
            summary = "Download an object content, entirely or partially (single Range)",
            description = "Always served as an attachment (object name, or its id when unnamed), with "
                    + "X-Content-Type-Options: nosniff and a sandbox Content-Security-Policy: never rendered by a "
                    + "browser.")
    @ApiResponse(responseCode = "200", description = "Whole content")
    @ApiResponse(responseCode = "206", description = "Requested range")
    @ApiResponse(responseCode = "404", description = "OBJECT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "UPLOAD_IN_PROGRESS (pending object still uploaded in parts)")
    @ApiResponse(responseCode = "416", description = "RANGE_NOT_SATISFIABLE")
    @GetMapping(ApiPaths.OBJECT_CONTENT)
    ResponseEntity<Resource> content(
            @PathVariable("id") UUID id,
            @Parameter(description = "Single byte range, e.g. bytes=0-1023")
                    @RequestHeader(value = HttpHeaders.RANGE, required = false)
                    @Nullable
                    String range,
            @Parameter(description = "Read the pending version written in this transaction, if any")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId);

    /** Remplace le contenu d'un objet ; son identifiant ne change pas. */
    @Operation(
            summary = "Replace an object content (same identifier)",
            description = "Content type and metadata are replaced too; the name is kept unless a new one is given.",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content =
                                    @Content(
                                            mediaType = "application/octet-stream",
                                            schema = @Schema(type = "string", format = "binary"))))
    @ApiResponse(responseCode = "200", description = "Content replaced (or pending replacement recorded)")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_CONTENT_TYPE, INVALID_TTL, CONFLICTING_TRANSACTION_HEADERS")
    @ApiResponse(responseCode = "404", description = "OBJECT_NOT_FOUND, TRANSACTION_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "CONCURRENT_UPDATE, TRANSACTION_CLOSED, OBJECT_LOCKED, UPLOAD_IN_PROGRESS")
    @ApiResponse(responseCode = "413", description = "OBJECT_TOO_LARGE (Content-Length over the maximum size)")
    @PutMapping(path = ApiPaths.OBJECT_CONTENT, produces = APPLICATION_JSON_VALUE)
    ObjectResponse replace(
            @PathVariable("id") UUID id,
            @Parameter(description = "New name, current name kept when absent")
                    @RequestParam(value = "name", required = false)
                    @Nullable
                    String name,
            @RequestHeader(HttpHeaders.CONTENT_LENGTH) long contentLength,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) @Nullable String contentType,
            @RequestHeader(value = OStoreHeaders.META, required = false) @Nullable List<String> metadata,
            @Parameter(description = "Stage the replacement in this open transaction (applied on commit)")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId,
            @Parameter(description = "Stage the replacement in a new transaction with this ISO-8601 lifetime")
                    @RequestHeader(value = OStoreHeaders.PENDING_TTL, required = false)
                    @Nullable
                    String pendingTtl,
            @RequestBody InputStreamResource content);

    /** Copie un objet en un nouvel objet, éventuellement dans un autre bucket. */
    @Operation(summary = "Copy an object into a new object")
    @ApiResponse(responseCode = "201", description = "Copy stored, new identifier returned")
    @ApiResponse(responseCode = "404", description = "OBJECT_NOT_FOUND, BUCKET_NOT_FOUND, TRANSACTION_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "TRANSACTION_CLOSED, OBJECT_LOCKED (pending source outside its transaction),"
                    + " UPLOAD_IN_PROGRESS (pending source still uploaded in parts)")
    @ApiResponse(responseCode = "413", description = "OBJECT_TOO_LARGE (source over the maximum size)")
    @PostMapping(path = ApiPaths.OBJECT_COPY, consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ObjectResponse copy(
            @PathVariable("id") UUID id,
            @Parameter(description = "Join this open transaction (copy stays PENDING until commit)")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId,
            @Parameter(description = "Create a transaction for this copy only, with this ISO-8601 lifetime")
                    @RequestHeader(value = OStoreHeaders.PENDING_TTL, required = false)
                    @Nullable
                    String pendingTtl,
            @Valid @RequestBody CopyObjectRequest request);

    /**
     * Supprime un objet ; son contenu est purgé ensuite. Un objet en attente ne se supprime que dans sa transaction
     * (ADR-0016). Sur un objet validé, l'en-tête de transaction est sans effet : la suppression est immédiate.
     */
    @Operation(summary = "Delete an object")
    @ApiResponse(responseCode = "204", description = "Object deleted")
    @ApiResponse(responseCode = "404", description = "OBJECT_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "OBJECT_LOCKED (a replacement is pending, or a pending object outside its transaction), "
                    + "TRANSACTION_CLOSED, UPLOAD_IN_PROGRESS (pending object still uploaded in parts: abort the "
                    + "upload instead)")
    @DeleteMapping(ApiPaths.OBJECT)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(
            @PathVariable("id") UUID id,
            @Parameter(
                            description = "Transaction of the pending object to delete; ignored for an active object, "
                                    + "which is deleted immediately")
                    @RequestHeader(value = OStoreHeaders.TRANSACTION_ID, required = false)
                    @Nullable
                    UUID transactionId);
}
