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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

/** Adresse d'écoute par défaut selon la sécurité (ADR-0008 §1). */
class ListenAddressEnvironmentPostProcessorTest {

    private final ListenAddressEnvironmentPostProcessor postProcessor = new ListenAddressEnvironmentPostProcessor();

    @Test
    void should_listen_on_all_interfaces_when_secured() {
        // Aucune adresse imposée : le serveur écoute sur toutes les interfaces, IPv4 et IPv6
        assertThat(addressWith(new MockEnvironment())).isNull();
        assertThat(addressWith(new MockEnvironment().withProperty("ostore.security.enabled", "true")))
                .isNull();
    }

    @Test
    void should_listen_locally_when_security_is_disabled() {
        assertThat(addressWith(new MockEnvironment().withProperty("ostore.security.enabled", "false")))
                .isEqualTo("127.0.0.1");
    }

    @Test
    void should_keep_an_explicit_address() {
        var environment = new MockEnvironment()
                .withProperty("ostore.security.enabled", "false")
                .withProperty("server.address", "10.0.0.5");

        assertThat(addressWith(environment)).isEqualTo("10.0.0.5");
    }

    private String addressWith(MockEnvironment environment) {
        postProcessor.postProcessEnvironment(environment, new SpringApplication());
        return environment.getProperty("server.address");
    }
}
