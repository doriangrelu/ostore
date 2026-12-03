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

import java.util.Map;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * Utilisateur de la console connecté par code d'autorisation (ADR-0008 §4) : identité de l'ID token, droits tirés
 * du <em>jeton d'accès</em> avec la même règle que pour l'API (§3). Le jeton d'accès est vérifié comme un jeton reçu
 * par l'API (signature ou introspection) ; refusé, la connexion échoue.
 */
public final class AccessTokenRights implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private static final Logger LOG = LoggerFactory.getLogger(AccessTokenRights.class);

    private final OidcUserService users = new OidcUserService();

    private final ClaimRights rights;

    private final Function<String, Map<String, ?>> claims;

    /**
     * @param rights règle des droits, celle de l'API
     * @param claims claims d'un jeton d'accès vérifié, par le vérificateur configuré pour l'API
     */
    public AccessTokenRights(ClaimRights rights, Function<String, Map<String, ?>> claims) {
        this.rights = rights;
        this.claims = claims;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) {
        var user = users.loadUser(request);
        var authorities =
                rights.authoritiesOf(verifiedClaims(request.getAccessToken().getTokenValue()));
        return new DefaultOidcUser(authorities, user.getIdToken(), user.getUserInfo());
    }

    private Map<String, ?> verifiedClaims(String accessToken) {
        try {
            return claims.apply(accessToken);
        } catch (RuntimeException exception) {
            LOG.warn("Console sign-in refused: the access token could not be verified", exception);
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "The access token could not be verified", null),
                    exception);
        }
    }
}
