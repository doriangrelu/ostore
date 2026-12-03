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
package io.github.doriangrelu.ostore.infrastructure.properties;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.doriangrelu.ostore.infrastructure.properties.SecurityProperties.Authorities;
import org.junit.jupiter.api.Test;

/** Réglages des droits refusés au démarrage plutôt que d'élargir ou de brouiller les accès (ADR-0008 §3). */
class SecurityPropertiesTest {

    @Test
    void should_refuse_a_blank_right_value() {
        // Une valeur vide accorderait le droit à tout jeton dont le claim est vide
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Authorities("scope", " ", "ostore.write", "ostore.admin"))
                .withMessageContaining("ostore.security.authorities.read");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Authorities("", "ostore.read", "ostore.write", "ostore.admin"))
                .withMessageContaining("ostore.security.authorities.claim");
    }

    @Test
    void should_refuse_the_same_value_for_two_rights() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Authorities("scope", "ostore.read", "ostore.admin", "ostore.admin"))
                .withMessageContaining("ostore.security.authorities.write")
                .withMessageContaining("ostore.security.authorities.admin");
    }
}
