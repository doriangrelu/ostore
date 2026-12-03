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
import io.github.doriangrelu.ostore.it.support.SecuredPostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Droits tirés des rôles de realm Keycloak ({@code realm_access.roles}) plutôt que des scopes (ADR-0008 §3). */
class SecurityRolesClaimPostgresIT extends SecuredPostgresIntegrationTest {

    @DynamicPropertySource
    static void readRealmRoles(DynamicPropertyRegistry registry) {
        registry.add("ostore.security.authorities.claim", () -> "realm_access.roles");
        registry.add("ostore.security.authorities.admin", () -> "ostore-admin");
    }

    @Test
    void should_grant_rights_from_realm_roles() {
        var body = "{\"name\":\"" + uniqueBucketName() + "\"}";

        // Then : le rôle de realm ostore-admin donne l'administration ; un scope seul ne donne plus rien
        assertThat(rest(token("ostore-admin"))
                        .exchange(HttpMethod.POST, ApiPaths.BUCKETS, body)
                        .getStatusCode()
                        .value())
                .isEqualTo(201);
        assertThat(rest(token("ostore-reader"))
                        .exchange(HttpMethod.GET, ApiPaths.BUCKETS, null)
                        .getStatusCode()
                        .value())
                .isEqualTo(403);
    }
}
