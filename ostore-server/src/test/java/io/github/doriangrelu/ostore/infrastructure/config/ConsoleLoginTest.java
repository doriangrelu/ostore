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
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/** Console active, sécurité active, sans enregistrement du client de la console : refus de démarrer (ADR-0008 §4). */
class ConsoleLoginTest {

    @Test
    void should_refuse_to_start_without_any_client_registration() {
        var noBeans = new DefaultListableBeanFactory();

        assertThatIllegalStateException()
                .isThrownBy(
                        () -> ConsoleLogin.registrations(noBeans.getBeanProvider(ClientRegistrationRepository.class)))
                .withMessageContaining("spring.security.oauth2.client.registration.ostore-console")
                .withMessageContaining("ostore.console.enabled=false");
    }

    @Test
    void should_refuse_to_start_without_the_console_registration() {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("registrations", new InMemoryClientRegistrationRepository(other()));

        assertThatIllegalStateException()
                .isThrownBy(() -> ConsoleLogin.registrations(beans.getBeanProvider(ClientRegistrationRepository.class)))
                .withMessageContaining("spring.security.oauth2.client.registration.ostore-console");
    }

    private static ClientRegistration other() {
        return ClientRegistration.withRegistrationId("other")
                .clientId("other")
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri("https://idp.example.org/token")
                .build();
    }
}
