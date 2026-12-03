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
package io.github.doriangrelu.ostore.api.rest.mapper;

import io.github.doriangrelu.ostore.contract.dto.AccessRight;
import io.github.doriangrelu.ostore.contract.dto.IdentityResponse;
import java.util.EnumSet;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.server.resource.authentication.AbstractOAuth2TokenAuthenticationToken;

/** Identité de l'appelant pour l'API (ADR-0008 §3). */
public final class IdentityDtoMapper {

    private static final String ANONYMOUS = "anonymous";

    private static final String PREFERRED_USERNAME = "preferred_username";

    private IdentityDtoMapper() {}

    /**
     * Identité d'une authentification. Anonyme (ou absente) : la sécurité est coupée, car sinon {@code /me} exige une
     * authentification ; l'appelant a alors tous les droits.
     */
    public static IdentityResponse toIdentityResponse(@Nullable Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return new IdentityResponse(ANONYMOUS, false, EnumSet.allOf(AccessRight.class));
        }

        var rights = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .flatMap(authority ->
                        io.github.doriangrelu.ostore.domain.model.AccessRight.fromAuthority(authority).stream())
                .map(right -> AccessRight.valueOf(right.name()))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(AccessRight.class)));
        return new IdentityResponse(nameOf(authentication), true, rights);
    }

    private static String nameOf(Authentication authentication) {
        if (authentication instanceof AbstractOAuth2TokenAuthenticationToken<?> token
                && token.getTokenAttributes().get(PREFERRED_USERNAME) instanceof String username) {
            return username;
        }
        // Administrateur connecté à la console (ADR-0008 §4)
        if (authentication.getPrincipal() instanceof OidcUser user && user.getPreferredUsername() != null) {
            return user.getPreferredUsername();
        }
        return authentication.getName();
    }
}
