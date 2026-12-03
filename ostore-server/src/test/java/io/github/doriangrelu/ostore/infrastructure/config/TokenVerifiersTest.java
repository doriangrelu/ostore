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
package io.github.doriangrelu.ostore.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

/** Sécurité active sans source de vérification des jetons : refus de démarrer, jamais une API ouverte (ADR-0008). */
class TokenVerifiersTest {

    private final DefaultListableBeanFactory noBeans = new DefaultListableBeanFactory();

    @Test
    void should_refuse_to_start_without_an_issuer_in_jwt_mode() {
        assertThatIllegalStateException()
                .isThrownBy(() -> TokenVerifiers.jwtDecoder(noBeans.getBeanProvider(JwtDecoder.class)))
                .withMessageContaining("spring.security.oauth2.resourceserver.jwt.issuer-uri")
                .withMessageContaining("ostore.security.enabled=false");
    }

    @Test
    void should_refuse_to_start_without_an_introspection_endpoint_in_opaque_mode() {
        assertThatIllegalStateException()
                .isThrownBy(() -> TokenVerifiers.introspector(noBeans.getBeanProvider(OpaqueTokenIntrospector.class)))
                .withMessageContaining("spring.security.oauth2.resourceserver.opaquetoken.introspection-uri");
    }
}
