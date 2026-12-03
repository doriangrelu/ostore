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

import io.github.doriangrelu.ostore.contract.api.BucketApi;
import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.contract.dto.BucketListResponse;
import io.github.doriangrelu.ostore.contract.dto.BucketResponse;
import io.github.doriangrelu.ostore.contract.dto.BucketStorageStatusResponse;
import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.DriverListResponse;
import io.github.doriangrelu.ostore.contract.dto.DriverResponse;
import io.github.doriangrelu.ostore.contract.dto.IdentityResponse;
import io.github.doriangrelu.ostore.contract.dto.LayoutListResponse;
import io.github.doriangrelu.ostore.contract.dto.UpdateBucketStorageRequest;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

/**
 * Client REST de test qui implémente les interfaces du contrat, comme le ferait un client tiers.
 *
 * <p>Une erreur HTTP lève une {@code HttpClientErrorException} (voir {@code IntegrationScenario#problemOf}).
 */
public final class OStoreRestClient implements BucketApi {

    private final RestClient http;

    public OStoreRestClient(String baseUrl) {
        this(baseUrl, null);
    }

    /** Client qui présente {@code bearerToken} en {@code Authorization: Bearer} (aucun en-tête s'il est nul). */
    public OStoreRestClient(String baseUrl, @Nullable String bearerToken) {
        this.http = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .defaultHeaders(headers -> {
                    if (bearerToken != null) {
                        headers.setBearerAuth(bearerToken);
                    }
                })
                .build();
    }

    @Override
    public @Nullable BucketResponse create(@NonNull CreateBucketRequest request) {
        return http.post()
                .uri(ApiPaths.BUCKETS)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(BucketResponse.class);
    }

    @Override
    public @Nullable BucketListResponse list() {
        return http.get().uri(ApiPaths.BUCKETS).retrieve().body(BucketListResponse.class);
    }

    @Override
    public @Nullable BucketResponse get(@NonNull String name) {
        return http.get().uri(ApiPaths.BUCKETS + "/{name}", name).retrieve().body(BucketResponse.class);
    }

    @Override
    public void delete(@NonNull String name) {
        http.delete().uri(ApiPaths.BUCKETS + "/{name}", name).retrieve().toBodilessEntity();
    }

    /** Nouveaux réglages de stockage d'un bucket ({@code BucketApi#updateStorage}). */
    @Override
    public @Nullable BucketResponse updateStorage(@NonNull String name, @NonNull UpdateBucketStorageRequest request) {
        return http.put()
                .uri(ApiPaths.BUCKET_STORAGE, name)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(BucketResponse.class);
    }

    /** Réglages de stockage d'un bucket et état de leur migration. */
    @Override
    public @Nullable BucketStorageStatusResponse storageStatus(@NonNull String name) {
        return http.get().uri(ApiPaths.BUCKET_STORAGE, name).retrieve().body(BucketStorageStatusResponse.class);
    }

    /** Instances de drivers configurées ({@code DriverApi#list}, dont le nom croise celui de {@code BucketApi}). */
    public @Nullable DriverListResponse drivers() {
        return http.get().uri(ApiPaths.DRIVERS).retrieve().body(DriverListResponse.class);
    }

    /** Détail d'une instance de driver. */
    public @Nullable DriverResponse driver(String id) {
        return http.get().uri(ApiPaths.DRIVER, id).retrieve().body(DriverResponse.class);
    }

    /** Identité et droits de l'appelant ({@code IdentityApi#me}). */
    public IdentityResponse identity() {
        return Objects.requireNonNull(http.get().uri(ApiPaths.ME).retrieve().body(IdentityResponse.class));
    }

    /** Stratégies de chemins disponibles. */
    public @Nullable LayoutListResponse layouts() {
        return http.get().uri(ApiPaths.LAYOUTS).retrieve().body(LayoutListResponse.class);
    }

    /**
     * Page servie par OStore hors de l'API (console), sans lever d'erreur sur un statut 4xx : statut, en-têtes et
     * contenu sont rendus tels quels. Les redirections sont suivies par le client HTTP.
     */
    public ResponseEntity<String> page(String path) {
        return http.get()
                .uri(path)
                .accept(MediaType.TEXT_HTML, MediaType.ALL)
                .exchange((request, response) -> ResponseEntity.status(response.getStatusCode())
                        .headers(response.getHeaders())
                        .body(new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    /** Document OpenAPI publié par le serveur. */
    public String openApiDocument() {
        return http.get().uri("/v3/api-docs").retrieve().body(String.class);
    }

    /**
     * Appel brut de l'API, sans lever d'erreur sur un statut 4xx : statut, en-têtes et corps (JSON éventuel) rendus
     * tels quels. Sert aux scénarios de sécurité, qui regardent les refus eux-mêmes.
     */
    public ResponseEntity<String> exchange(HttpMethod method, String path, @Nullable String jsonBody) {
        var request = http.method(method).uri(path);
        if (jsonBody != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(jsonBody);
        }
        return request.exchange((ignored, response) -> ResponseEntity.status(response.getStatusCode())
                .headers(response.getHeaders())
                .body(new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }
}
