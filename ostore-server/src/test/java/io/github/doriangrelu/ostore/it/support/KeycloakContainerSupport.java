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
package io.github.doriangrelu.ostore.it.support;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Keycloak partagé par les scénarios de sécurité (ADR-0008), démarré une fois pour toute la JVM de test.
 *
 * <p>Realm {@value #REALM} : un client par droit ({@code ostore-reader}, {@code ostore-writer}, {@code ostore-admin}),
 * un client sans droit ({@code ostore-nobody}), et {@code ostore-server}, client d'introspection d'OStore. Le secret
 * de chaque client est son identifiant. Les jetons ont {@code ostore-server} pour audience : Keycloak n'accepte
 * d'introspecter un jeton que pour un client de son audience. Realm {@code other} : un émetteur que OStore ne
 * reconnaît pas.
 */
public final class KeycloakContainerSupport {

    public static final String REALM = "ostore";

    /** Client d'introspection d'OStore (mode opaque), secret identique. */
    public static final String INTROSPECTION_CLIENT = "ostore-server";

    private static final KeycloakContainer KEYCLOAK = start();

    private KeycloakContainerSupport() {}

    private static KeycloakContainer start() {
        var keycloak = new KeycloakContainer()
                .withRealmImportFiles("/keycloak/ostore-realm.json", "/keycloak/other-realm.json");
        keycloak.start();
        return keycloak;
    }

    /** Émetteur des jetons du realm {@value #REALM}. */
    public static String issuerUri() {
        return realmUri(REALM);
    }

    /** Endpoint d'introspection du realm {@value #REALM}. */
    public static String introspectionUri() {
        return issuerUri() + "/protocol/openid-connect/token/introspect";
    }

    /** Jeton d'accès du client {@code clientId} (grant client credentials), dans le realm {@value #REALM}. */
    public static String token(String clientId) {
        return tokenFrom(REALM, clientId);
    }

    /** Jeton valide, mais émis par un autre realm qu'OStore ne connaît pas. */
    public static String tokenFromOtherRealm() {
        return tokenFrom("other", "ostore-admin");
    }

    private static String tokenFrom(String realm, String clientId) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientId);
        var response = RestClient.create()
                .post()
                .uri(realmUri(realm) + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        return (String) Objects.requireNonNull(response).get("access_token");
    }

    private static String realmUri(String realm) {
        return KEYCLOAK.getAuthServerUrl() + "/realms/" + realm;
    }
}
