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
package io.github.doriangrelu.ostore.it.scenario;

import static io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport.token;
import static io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport.tokenFromOtherRealm;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * Authentification de l'API (ADR-0008), sécurité active : jeton absent, jeton d'un autre émetteur, jeton valide.
 * Identiques en JWT et en jeton opaque ; les jetons viennent de {@link KeycloakContainerSupport}.
 */
public interface SecurityScenarios extends IntegrationScenario {

    @Test
    default void should_refuse_a_call_without_token() {
        var response = rest().exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);

        // Then : 401, au format ProblemDetail, avec le défi Bearer standard
        assertRefused(response, 401, "UNAUTHENTICATED");
        assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    @Test
    default void should_refuse_a_token_from_another_issuer() {
        var response = rest(tokenFromOtherRealm()).exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);

        assertRefused(response, 401, "UNAUTHENTICATED");
    }

    @Test
    default void should_accept_a_valid_token_without_creating_a_session() {
        var response = rest(token("ostore-admin")).exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);

        // Then : l'appel passe, sans session HTTP (appelant sans état)
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    default void should_serve_the_openapi_description_without_token() {
        assertThat(rest().exchange(HttpMethod.GET, "/v3/api-docs", null)
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
    }

    /** Refus au format ProblemDetail : statut HTTP et code métier. */
    private static void assertRefused(ResponseEntity<String> response, int status, String code) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).hasToString("application/problem+json");
        assertThat(response.getBody()).contains("\"code\":\"" + code + "\"");
    }
}
