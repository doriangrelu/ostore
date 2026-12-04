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

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.it.support.ConsoleBrowser;
import io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport;
import io.github.doriangrelu.ostore.it.support.SecuredPostgresIntegrationTest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Connexion à la console (ADR-0008 §4) : code d'autorisation auprès de Keycloak, session serveur protégée par le
 * jeton CSRF, droits tirés du jeton d'accès, déconnexion. Les appels porteurs d'un jeton restent sans état.
 */
class ConsoleLoginPostgresIT extends SecuredPostgresIntegrationTest {

    private static final String USER = "console-admin";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void enableTheConsoleLogin(DynamicPropertyRegistry registry) {
        registry.add("ostore.security.token-type", () -> "jwt");
        registry.add("ostore.console.enabled", () -> "true");
        var registration = "spring.security.oauth2.client.registration.ostore-console.";
        registry.add(registration + "client-id", () -> "ostore-console");
        registry.add(registration + "client-secret", () -> "ostore-console");
        registry.add(registration + "scope", () -> "openid,profile");
        registry.add(
                "spring.security.oauth2.client.provider.ostore-console.issuer-uri",
                KeycloakContainerSupport::issuerUri);
    }

    @Test
    void should_sign_in_with_the_authorization_code() {
        // Given : un administrateur sur la console
        var browser = browser();

        // When : il se connecte auprès du fournisseur
        var landing = browser.login(USER, USER);

        // Then : il revient sur la console, avec une session et un jeton CSRF
        assertThat(landing.statusCode())
                .as("%s %s", landing.uri(), landing.body())
                .isEqualTo(200);
        assertThat(landing.uri().getPath()).isEqualTo("/console/");
        var me = browser.get(ApiPaths.ME);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(browser.cookie(ConsoleBrowser.CSRF_COOKIE)).isPresent();

        // And : le cookie de session n'est ni lisible par un script, ni envoyé par une requête tierce qui modifie
        assertThat(browser.setCookieHeaders())
                .filteredOn(header -> header.startsWith("JSESSIONID="))
                .isNotEmpty()
                .allSatisfy(header -> assertThat(header).contains("HttpOnly").containsIgnoringCase("SameSite=Lax"));

        // And : ses droits viennent du jeton d'accès (l'ID token n'a pas de claim scope)
        var identity = json(me);
        assertThat(identity.get("name").asString()).isEqualTo(USER);
        assertThat(identity.get("securityEnabled").asBoolean()).isTrue();
        assertThat(identity.get("rights").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("READ", "WRITE", "ADMIN");
    }

    @Test
    void should_require_the_csrf_token_with_a_session() {
        // Given : un administrateur connecté
        var browser = browser();
        browser.login(USER, USER);
        browser.get(ApiPaths.ME);

        // When : un appel en session sans le jeton CSRF
        var forged = browser.send("POST", ApiPaths.BUCKETS, bucketJson(), false);

        // Then : refusé, comme le ferait une page tierce
        assertThat(forged.statusCode()).isEqualTo(403);
        assertThat(json(forged).get("code").asString()).isEqualTo("ACCESS_DENIED");

        // And : avec le jeton, l'appel passe
        assertThat(browser.send("POST", ApiPaths.BUCKETS, bucketJson(), true).statusCode())
                .isEqualTo(201);
    }

    @Test
    void should_answer_401_without_a_session() {
        // When : la console appelle l'API sans être connectée
        var response = browser().get(ApiPaths.BUCKETS);

        // Then : 401 et non une redirection, la console mène elle-même à la connexion
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.uri().getPath()).isEqualTo(ApiPaths.BUCKETS);
        assertThat(json(response).get("code").asString()).isEqualTo("UNAUTHENTICATED");

        // And : un appel anonyme ne crée pas de session sur le serveur
        assertThat(response.headers().allValues("Set-Cookie")).noneMatch(header -> header.startsWith("JSESSIONID="));
    }

    @Test
    void should_not_add_the_session_rights_to_a_token() {
        // Given : un administrateur connecté, dont le navigateur porte la session
        var browser = browser();
        browser.login(USER, USER);
        browser.get(ApiPaths.ME);

        // When : un appel porte cette session et le jeton d'un lecteur
        var response = browser.sendWithToken("POST", ApiPaths.BUCKETS, bucketJson(), token("ostore-reader"));

        // Then : seuls les droits du jeton comptent, la session est ignorée
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(json(response).get("code").asString()).isEqualTo("ACCESS_DENIED");
    }

    @Test
    void should_answer_401_when_the_sign_in_fails() {
        // When : le fournisseur renvoie vers OStore une réponse qui ne correspond à aucune connexion engagée
        var response = browser().get("/login/oauth2/code/ostore-console?code=forged&state=forged");

        // Then : 401, sans redirection qui relancerait la connexion en boucle
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.uri().getPath()).isEqualTo("/login/oauth2/code/ostore-console");
        assertThat(json(response).get("code").asString()).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void should_sign_out() {
        // Given : un administrateur connecté
        var browser = browser();
        browser.login(USER, USER);
        browser.get(ApiPaths.ME);

        // When : il se déconnecte, et sans le jeton CSRF la déconnexion est refusée
        assertThat(browser.send("POST", "/console/logout", null, false).statusCode())
                .isEqualTo(403);
        var logout = browser.send("POST", "/console/logout", null, true);

        // Then : la console reçoit l'adresse de déconnexion du fournisseur, qui ramène à la console
        assertThat(logout.statusCode()).isEqualTo(200);
        var redirect = json(logout).get("redirect").asString();
        assertThat(redirect)
                .startsWith(KeycloakContainerSupport.issuerUri() + "/protocol/openid-connect/logout")
                .contains("post_logout_redirect_uri=")
                .contains("id_token_hint=");

        // And : la session n'existe plus
        assertThat(browser.get(ApiPaths.ME).statusCode()).isEqualTo(401);
    }

    @Test
    void should_record_the_console_user_on_a_transaction() {
        // Given : un administrateur connecté à la console
        var browser = browser();
        browser.login(USER, USER);
        browser.get(ApiPaths.ME);

        // When : il ouvre une transaction depuis la console
        var opened = browser.send("POST", ApiPaths.TRANSACTIONS, "{}", true);

        // Then : la transaction porte son nom lisible et son sujet
        assertThat(opened.statusCode()).as(opened.body()).isEqualTo(201);
        var openedBy = json(opened).get("openedBy");
        assertThat(openedBy.get("name").asString()).isEqualTo(USER);
        assertThat(openedBy.get("sub").asString()).isNotBlank().isNotEqualTo(USER);
    }

    @Test
    void should_keep_token_calls_stateless() {
        // When : un client de l'API appelle avec un jeton, sans jeton CSRF
        var response = rest(token("ostore-admin")).exchange(HttpMethod.POST, ApiPaths.BUCKETS, bucketJson());

        // Then : accepté, sans session ni cookie
        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getHeaders().get("Set-Cookie")).isNull();
    }

    private ConsoleBrowser browser() {
        return new ConsoleBrowser("http://127.0.0.1:" + port);
    }

    private String bucketJson() {
        return "{\"name\":\"" + uniqueBucketName() + "\"}";
    }

    private static JsonNode json(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }
}
