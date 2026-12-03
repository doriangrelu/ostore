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

import io.github.doriangrelu.ostore.infrastructure.properties.SecurityProperties;
import io.github.doriangrelu.ostore.infrastructure.security.ClaimRights;
import io.github.doriangrelu.ostore.infrastructure.security.TokenAuthentications;
import jakarta.servlet.DispatcherType;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.resource.OAuth2ResourceServerConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Chaîne de sécurité de l'API (ADR-0008). Active : jeton {@code Bearer} exigé, vérifié en JWT ou par introspection,
 * sans session ; droits tirés d'un claim du jeton et requis route par route (§3). Coupée ({@code ostore.security.enabled=false}) : tout est ouvert, comme avant M5.
 *
 * <p>Restent publics : la description OpenAPI (le contrat n'est pas un secret) et les fichiers de la console. Les
 * refus ({@code 401}, {@code 403}) sont écrits par les composants de l'adaptateur REST, reçus par leur seul type
 * Spring Security.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityConfiguration.class);

    @Bean
    SecurityFilterChain ostoreSecurityFilterChain(
            HttpSecurity http,
            SecurityProperties properties,
            ObjectProvider<JwtDecoder> jwtDecoders,
            ObjectProvider<OpaqueTokenIntrospector> introspectors,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler deniedHandler,
            Consumer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> routes) {
        // Les en-têtes de cache restent ceux d'OStore (contenus, console) ; ni session ni CSRF : appelants sans état.
        http.headers(headers -> headers.cacheControl(cache -> cache.disable()))
                .csrf(csrf -> csrf.disable())
                // Pas de déconnexion par défaut (redirection vers une page /login absente) : appelants sans session.
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (!properties.enabled()) {
            LOG.warn("Security disabled (ostore.security.enabled=false): the API is open to anyone who reaches it");
            http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
            return http.build();
        }

        http.authorizeHttpRequests(requests -> {
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                            .permitAll()
                            .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/console", "/console/**")
                            .permitAll();
                    // Droit requis par route de l'API (adaptateur REST), puis authentification seule ailleurs.
                    routes.accept(requests);
                    requests.anyRequest().authenticated();
                })
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler))
                .oauth2ResourceServer(server -> {
                    server.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler);
                    verifyTokens(server, properties, jwtDecoders, introspectors);
                });
        return http.build();
    }

    private static void verifyTokens(
            OAuth2ResourceServerConfigurer<HttpSecurity> server,
            SecurityProperties properties,
            ObjectProvider<JwtDecoder> jwtDecoders,
            ObjectProvider<OpaqueTokenIntrospector> introspectors) {
        var rights = new ClaimRights(properties.authorities());
        switch (properties.tokenType()) {
            case JWT ->
                server.jwt(jwt -> jwt.decoder(TokenVerifiers.jwtDecoder(jwtDecoders))
                        .jwtAuthenticationConverter(TokenAuthentications.jwt(rights)));
            case OPAQUE ->
                server.opaqueToken(opaque -> opaque.introspector(TokenVerifiers.introspector(introspectors))
                        .authenticationConverter(TokenAuthentications.opaque(rights)));
        }
    }
}
