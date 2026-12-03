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
package io.github.doriangrelu.ostore.infrastructure.security;

import static io.github.doriangrelu.ostore.domain.model.AccessRight.ADMIN;
import static io.github.doriangrelu.ostore.domain.model.AccessRight.READ;
import static io.github.doriangrelu.ostore.domain.model.AccessRight.WRITE;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.infrastructure.properties.SecurityProperties.Authorities;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Droits tirés d'un claim du jeton (ADR-0008 §3) : règle pure et combinatoire, testée unitairement (ADR-0011). */
class ClaimRightsTest {

    private final ClaimRights scopes =
            new ClaimRights(new Authorities("scope", "ostore.read", "ostore.write", "ostore.admin"));

    private final ClaimRights realmRoles =
            new ClaimRights(new Authorities("realm_access.roles", "ostore-reader", "ostore-writer", "ostore-admin"));

    @Test
    void should_read_rights_from_a_space_separated_scope() {
        assertThat(scopes.rightsOf(Map.of("scope", "openid ostore.read profile")))
                .containsExactly(READ);
    }

    @Test
    void should_imply_lower_rights() {
        assertThat(scopes.rightsOf(Map.of("scope", List.of("ostore.write")))).containsExactlyInAnyOrder(WRITE, READ);
        assertThat(scopes.rightsOf(Map.of("scope", "ostore.admin"))).containsExactlyInAnyOrder(ADMIN, WRITE, READ);
    }

    @Test
    void should_follow_a_dotted_claim_path() {
        var claims = Map.<String, Object>of("realm_access", Map.of("roles", List.of("default-roles", "ostore-admin")));

        assertThat(realmRoles.rightsOf(claims)).containsExactlyInAnyOrder(ADMIN, WRITE, READ);
    }

    @Test
    void should_grant_nothing_when_the_claim_is_missing_or_malformed() {
        assertThat(scopes.rightsOf(Map.of())).isEmpty();
        assertThat(scopes.rightsOf(Map.of("scope", 42))).isEmpty();
        assertThat(realmRoles.rightsOf(Map.of("realm_access", "ostore-admin"))).isEmpty();
        assertThat(realmRoles.rightsOf(Map.of("other", Map.of("roles", List.of("ostore-admin")))))
                .isEmpty();
    }
}
