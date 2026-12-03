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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

/**
 * Vérificateurs de jetons créés par Spring Boot à partir de {@code spring.security.oauth2.resourceserver.*}. Sécurité
 * active sans vérificateur : le démarrage échoue, plutôt que de servir une API ouverte.
 */
final class TokenVerifiers {

    private static final String HOW_TO_DISABLE = " (or set ostore.security.enabled=false, for development only)";

    private TokenVerifiers() {}

    static JwtDecoder jwtDecoder(ObjectProvider<JwtDecoder> decoders) {
        var decoder = decoders.getIfAvailable();
        if (decoder == null) {
            throw new IllegalStateException("ostore.security.token-type=jwt requires "
                    + "spring.security.oauth2.resourceserver.jwt.issuer-uri or jwk-set-uri" + HOW_TO_DISABLE);
        }
        return decoder;
    }

    static OpaqueTokenIntrospector introspector(ObjectProvider<OpaqueTokenIntrospector> introspectors) {
        var introspector = introspectors.getIfAvailable();
        if (introspector == null) {
            throw new IllegalStateException("ostore.security.token-type=opaque requires "
                    + "spring.security.oauth2.resourceserver.opaquetoken.introspection-uri, client-id and "
                    + "client-secret" + HOW_TO_DISABLE);
        }
        return introspector;
    }
}
