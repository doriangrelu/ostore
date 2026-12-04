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
package io.github.doriangrelu.ostore.it.client;

import io.github.doriangrelu.ostore.contract.api.UploadApi;
import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.contract.constant.OStoreHeaders;
import io.github.doriangrelu.ostore.contract.dto.CompleteUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.CompletedPart;
import io.github.doriangrelu.ostore.contract.dto.ObjectResponse;
import io.github.doriangrelu.ostore.contract.dto.PartResponse;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.UploadResponse;
import java.io.ByteArrayInputStream;
import java.net.http.HttpClient;
import java.util.Arrays;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Client REST de test des envois en plusieurs parties, qui implémente l'interface du contrat. Les parties sont envoyées
 * en flux (client HTTP du JDK, taille fixée par {@code Content-Length}), comme les contenus d'objets.
 */
public final class UploadRestClient implements UploadApi {

    private final RestClient http;

    public UploadRestClient(String baseUrl) {
        var jdk = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        this.http = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(new JdkClientHttpRequestFactory(jdk))
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public UploadResponse start(
            String bucket, @Nullable UUID transactionId, @Nullable String pendingTtl, StartUploadRequest request) {
        return http.post()
                .uri(ApiPaths.BUCKET_UPLOADS, bucket)
                .headers(headers -> transactionHeaders(headers, transactionId, pendingTtl))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(UploadResponse.class);
    }

    /** Raccourci : démarrage sans en-tête transactionnel (objet actif dès la finalisation). */
    public UploadResponse start(String bucket, StartUploadRequest request) {
        return start(bucket, null, null, request);
    }

    @Override
    public UploadResponse startReplacement(
            UUID id, @Nullable UUID transactionId, @Nullable String pendingTtl, StartUploadRequest request) {
        return http.post()
                .uri(ApiPaths.OBJECT_UPLOADS, id)
                .headers(headers -> transactionHeaders(headers, transactionId, pendingTtl))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(UploadResponse.class);
    }

    /** Raccourci : remplacement sans en-tête transactionnel (nouveau contenu validé dès la finalisation). */
    public UploadResponse startReplacement(UUID id, StartUploadRequest request) {
        return startReplacement(id, null, null, request);
    }

    @Override
    public PartResponse putPart(UUID uploadId, int partNumber, long contentLength, InputStreamResource content) {
        return http.put()
                .uri(ApiPaths.UPLOAD_PART, uploadId, partNumber)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(contentLength)
                .body(content)
                .retrieve()
                .body(PartResponse.class);
    }

    /** Raccourci : partie dont le contenu est en mémoire. */
    public PartResponse putPart(UUID uploadId, int partNumber, byte[] content) {
        return putPart(
                uploadId, partNumber, content.length, new InputStreamResource(new ByteArrayInputStream(content)));
    }

    @Override
    public UploadResponse get(UUID uploadId) {
        return http.get().uri(ApiPaths.UPLOAD, uploadId).retrieve().body(UploadResponse.class);
    }

    @Override
    public ObjectResponse complete(UUID uploadId, CompleteUploadRequest request) {
        return http.post()
                .uri(ApiPaths.UPLOAD_COMPLETE, uploadId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(ObjectResponse.class);
    }

    /** Raccourci : finalisation avec les parties renvoyées à leur envoi, dans l'ordre donné. */
    public ObjectResponse complete(UUID uploadId, PartResponse... parts) {
        var list = Arrays.stream(parts)
                .map(part -> new CompletedPart(part.partNumber(), part.etag()))
                .toList();
        return complete(uploadId, new CompleteUploadRequest(list));
    }

    @Override
    public void abort(UUID uploadId) {
        http.delete().uri(ApiPaths.UPLOAD, uploadId).retrieve().toBodilessEntity();
    }

    private static void transactionHeaders(
            HttpHeaders headers, @Nullable UUID transactionId, @Nullable String pendingTtl) {
        if (transactionId != null) {
            headers.set(OStoreHeaders.TRANSACTION_ID, transactionId.toString());
        }
        if (pendingTtl != null) {
            headers.set(OStoreHeaders.PENDING_TTL, pendingTtl);
        }
    }
}
