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

import io.github.doriangrelu.ostore.infrastructure.properties.SecurityProperties.TokenType;
import io.github.doriangrelu.ostore.infrastructure.security.ClaimRights;
import io.github.doriangrelu.ostore.infrastructure.security.TokenAuthentications;
import java.util.Map;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.resource.OAuth2ResourceServerConfigurer;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

/**
 * Vérification des jetons d'accès choisie par {@code ostore.security.token-type} (ADR-0008 §2), partagée par l'API et
 * par la connexion à la console (§4).
 *
 * @param resourceServer vérification des jetons {@code Bearer} reçus par l'API, droits compris
 * @param claims claims d'un jeton d'accès vérifié ; lève une exception s'il est refusé
 */
record AccessTokens(
        Customizer<OAuth2ResourceServerConfigurer<HttpSecurity>> resourceServer,
        Function<String, Map<String, ?>> claims) {

    static AccessTokens of(
            TokenType type,
            ClaimRights rights,
            ObjectProvider<JwtDecoder> jwtDecoders,
            ObjectProvider<OpaqueTokenIntrospector> introspectors) {
        return switch (type) {
            case JWT -> {
                var decoder = TokenVerifiers.jwtDecoder(jwtDecoders);
                yield new AccessTokens(
                        server -> server.jwt(jwt ->
                                jwt.decoder(decoder).jwtAuthenticationConverter(TokenAuthentications.jwt(rights))),
                        token -> decoder.decode(token).getClaims());
            }
            case OPAQUE -> {
                var introspector = TokenVerifiers.introspector(introspectors);
                yield new AccessTokens(
                        server -> server.opaqueToken(opaque -> opaque.introspector(introspector)
                                .authenticationConverter(TokenAuthentications.opaque(rights))),
                        token -> introspector.introspect(token).getAttributes());
            }
        };
    }
}
