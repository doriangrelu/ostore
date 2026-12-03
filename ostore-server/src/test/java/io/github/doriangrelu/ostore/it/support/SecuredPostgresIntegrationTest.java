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

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Scénarios exécutés sur PostgreSQL avec la sécurité active (ADR-0008), contre le Keycloak de
 * {@link KeycloakContainerSupport}. Le type de jeton (JWT ou opaque) est fixé par la classe de test.
 */
public abstract class SecuredPostgresIntegrationTest extends PostgresIntegrationTest {

    @DynamicPropertySource
    static void secureTheApi(DynamicPropertyRegistry registry) {
        registry.add("ostore.security.enabled", () -> "true");
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KeycloakContainerSupport::issuerUri);
        registry.add(
                "spring.security.oauth2.resourceserver.opaquetoken.introspection-uri",
                KeycloakContainerSupport::introspectionUri);
        registry.add(
                "spring.security.oauth2.resourceserver.opaquetoken.client-id",
                () -> KeycloakContainerSupport.INTROSPECTION_CLIENT);
        registry.add(
                "spring.security.oauth2.resourceserver.opaquetoken.client-secret",
                () -> KeycloakContainerSupport.INTROSPECTION_CLIENT);
    }
}
