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

import io.github.doriangrelu.ostore.contract.api.TransactionApi;
import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.contract.dto.ExtendTransactionRequest;
import io.github.doriangrelu.ostore.contract.dto.ObjectListResponse;
import io.github.doriangrelu.ostore.contract.dto.OpenTransactionRequest;
import io.github.doriangrelu.ostore.contract.dto.TransactionListResponse;
import io.github.doriangrelu.ostore.contract.dto.TransactionResponse;
import io.github.doriangrelu.ostore.contract.dto.TransactionStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;

/** Client REST de test des transactions, qui implémente l'interface du contrat. */
public final class TransactionRestClient implements TransactionApi {

    private final RestClient http;

    public TransactionRestClient(String baseUrl) {
        this(baseUrl, null);
    }

    /** Client qui présente {@code bearerToken} en {@code Authorization: Bearer} (aucun en-tête s'il est nul). */
    public TransactionRestClient(String baseUrl, @Nullable String bearerToken) {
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
    public TransactionResponse open(OpenTransactionRequest request) {
        return http.post()
                .uri(ApiPaths.TRANSACTIONS)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(TransactionResponse.class);
    }

    /** Raccourci : ouverture avec une durée de vie donnée, sans référence. */
    public TransactionResponse open(@Nullable Duration ttl) {
        return open(new OpenTransactionRequest(ttl, null));
    }

    @Override
    public TransactionResponse get(UUID id) {
        return http.get().uri(ApiPaths.TRANSACTION, id).retrieve().body(TransactionResponse.class);
    }

    @Override
    public ObjectListResponse objects(UUID id, int limit, @Nullable String continuationToken) {
        return http.get()
                .uri(builder -> {
                    var variables = new HashMap<String, Object>();
                    variables.put("id", id);
                    builder.path(ApiPaths.TRANSACTION_OBJECTS).queryParam("limit", limit);
                    if (continuationToken != null) {
                        builder.queryParam("continuationToken", "{token}");
                        variables.put("token", continuationToken);
                    }
                    return builder.build(variables);
                })
                .retrieve()
                .body(ObjectListResponse.class);
    }

    @Override
    public TransactionListResponse list(
            @Nullable TransactionStatus status,
            @Nullable String reference,
            @Nullable Instant expiresBefore,
            int limit,
            @Nullable String continuationToken) {
        return http.get()
                .uri(builder -> {
                    var variables = new HashMap<String, Object>();
                    builder.path(ApiPaths.TRANSACTIONS).queryParam("limit", limit);
                    optionalParam(builder, variables, "status", status == null ? null : status.name());
                    optionalParam(builder, variables, "reference", reference);
                    optionalParam(
                            builder,
                            variables,
                            "expiresBefore",
                            expiresBefore == null ? null : expiresBefore.toString());
                    optionalParam(builder, variables, "continuationToken", continuationToken);
                    return builder.build(variables);
                })
                .retrieve()
                .body(TransactionListResponse.class);
    }

    private static void optionalParam(
            UriBuilder builder, Map<String, Object> variables, String name, @Nullable String value) {
        if (value != null) {
            builder.queryParam(name, "{" + name + "}");
            variables.put(name, value);
        }
    }

    @Override
    public TransactionResponse commit(UUID id) {
        return http.post().uri(ApiPaths.TRANSACTION_COMMIT, id).retrieve().body(TransactionResponse.class);
    }

    @Override
    public TransactionResponse rollback(UUID id) {
        return http.post().uri(ApiPaths.TRANSACTION_ROLLBACK, id).retrieve().body(TransactionResponse.class);
    }

    @Override
    public TransactionResponse extend(UUID id, ExtendTransactionRequest request) {
        return http.post()
                .uri(ApiPaths.TRANSACTION_EXTEND, id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(TransactionResponse.class);
    }
}
