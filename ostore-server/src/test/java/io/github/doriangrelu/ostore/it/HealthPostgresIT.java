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
package io.github.doriangrelu.ostore.it;

import static io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport.token;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.it.support.ConsoleBrowser;
import io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport;
import io.github.doriangrelu.ostore.it.support.SecuredPostgresIntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sondes de santé (ADR-0020), sécurité et console actives : liveness et readiness répondent sans jeton ni connexion,
 * sans détail ; aucun autre endpoint d'Actuator n'est exposé. Défense en profondeur : {@code info}, exposé ici comme
 * le serait un endpoint ajouté par erreur à {@code management.endpoints.web.exposure.include}, reste refusé à tous.
 */
class HealthPostgresIT extends SecuredPostgresIntegrationTest {

    private static final List<String> PROBES =
            List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness");

    // En-tête d'un navigateur : Actuator ne produit que du JSON, qu'il sert grâce au repli générique.
    private static final String BROWSER_ACCEPT = "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpClient client =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void enableTheConsoleLogin(DynamicPropertyRegistry registry) {
        registry.add("ostore.security.token-type", () -> "jwt");
        registry.add("ostore.console.enabled", () -> "true");
        registry.add("management.endpoints.web.exposure.include", () -> "health,info");
        var registration = "spring.security.oauth2.client.registration.ostore-console.";
        registry.add(registration + "client-id", () -> "ostore-console");
        registry.add(registration + "client-secret", () -> "ostore-console");
        registry.add(registration + "scope", () -> "openid,profile");
        registry.add(
                "spring.security.oauth2.client.provider.ostore-console.issuer-uri",
                KeycloakContainerSupport::issuerUri);
    }

    @Test
    void should_answer_liveness_and_readiness_without_token() throws Exception {
        for (var path : PROBES) {
            // When : une sonde sans jeton
            var response = get(path, null, null);

            // Then : 200 et l'état seul, sans composant ni détail
            assertThat(response.statusCode()).as(path).isEqualTo(200);
            assertUpWithoutDetails(path, response.body());
        }
    }

    @Test
    void should_answer_health_without_login_redirect() {
        // Given : une session de console, et une demande de page HTML
        var browser = new ConsoleBrowser("http://localhost:" + port);
        browser.login("console-admin", "console-admin");

        for (var path : PROBES) {
            // When : la sonde est appelée par un navigateur, avec puis sans session
            var withSession = browser.get(path);

            // Then : du JSON, jamais une redirection vers la connexion
            assertThat(withSession.statusCode()).as(path).isEqualTo(200);
            assertUpWithoutDetails(path, withSession.body());
        }
        assertHtmlRequestsAreNotRedirected();
    }

    @Test
    void should_hide_every_other_actuator_endpoint() throws Exception {
        var admin = token("ostore-admin");

        for (var path : List.of("/actuator", "/actuator/env", "/actuator/metrics")) {
            // Then : introuvable sans jeton comme avec un jeton d'administration
            assertThat(get(path, null, null).statusCode()).as(path).isEqualTo(404);
            assertThat(get(path, admin, null).statusCode())
                    .as(path + " (admin)")
                    .isEqualTo(404);
        }
    }

    @Test
    void should_deny_an_exposed_endpoint_other_than_health() throws Exception {
        // Given : un endpoint exposé autre que la santé, une session de console et un jeton d'administration
        var browser = new ConsoleBrowser("http://localhost:" + port);
        browser.login("console-admin", "console-admin");
        var admin = token("ostore-admin");

        // Then : refusé sans jeton, avec le jeton (chaîne de l'API) comme avec la session (chaîne de la console)
        assertThat(get("/actuator/info", null, null).statusCode()).isEqualTo(401);
        assertThat(get("/actuator/info", admin, null).statusCode()).isEqualTo(403);
        assertThat(browser.get("/actuator/info").statusCode()).isEqualTo(403);
    }

    /** L'état seul : ni composant ni détail (les noms des groupes de sondes, sur la racine, ne révèlent rien). */
    private static void assertUpWithoutDetails(String path, String body) {
        var json = JSON.readTree(body);
        assertThat(json.get("status").asString()).as(path).isEqualTo("UP");
        assertThat(json.has("components")).as(path).isFalse();
        assertThat(json.has("details")).as(path).isFalse();
    }

    private void assertHtmlRequestsAreNotRedirected() {
        for (var path : PROBES) {
            try {
                var response = get(path, null, BROWSER_ACCEPT);
                assertThat(response.statusCode()).as(path).isEqualTo(200);
            } catch (IOException | InterruptedException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    private HttpResponse<String> get(String path, String token, String accept)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (accept != null) {
            request.header("Accept", accept);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
