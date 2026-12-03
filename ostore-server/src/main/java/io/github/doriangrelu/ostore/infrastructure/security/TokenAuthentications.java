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

import java.time.Instant;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2TokenIntrospectionClaimNames;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenAuthenticationConverter;

/**
 * Authentification d'un jeton vérifié, avec les droits de {@link ClaimRights} à la place des autorités par défaut de
 * Spring Security ({@code SCOPE_…}).
 */
public final class TokenAuthentications {

    private TokenAuthentications() {}

    /** Jeton JWT vérifié par signature. */
    public static JwtAuthenticationConverter jwt(ClaimRights rights) {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> rights.authoritiesOf(jwt.getClaims()));
        return converter;
    }

    /** Jeton opaque vérifié par introspection : même jeton d'accès que par défaut, droits de {@link ClaimRights}. */
    public static OpaqueTokenAuthenticationConverter opaque(ClaimRights rights) {
        return (token, principal) -> {
            var authorities = rights.authoritiesOf(principal.getAttributes());
            var accessToken = new OAuth2AccessToken(
                    OAuth2AccessToken.TokenType.BEARER,
                    token,
                    principal.<Instant>getAttribute(OAuth2TokenIntrospectionClaimNames.IAT),
                    principal.<Instant>getAttribute(OAuth2TokenIntrospectionClaimNames.EXP));
            var authenticated = new DefaultOAuth2AuthenticatedPrincipal(
                    principal.getName(), principal.getAttributes(), authorities);
            return new BearerTokenAuthentication(authenticated, accessToken, authorities);
        };
    }
}
