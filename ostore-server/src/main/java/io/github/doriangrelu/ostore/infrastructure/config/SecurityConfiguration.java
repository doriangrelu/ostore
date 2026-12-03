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
import io.github.doriangrelu.ostore.infrastructure.security.AccessTokenRights;
import io.github.doriangrelu.ostore.infrastructure.security.ClaimRights;
import jakarta.servlet.DispatcherType;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Chaîne de sécurité de l'API (ADR-0008). Active : jeton {@code Bearer} exigé, vérifié en JWT ou par introspection,
 * sans session ; droits tirés d'un claim du jeton et requis route par route (§3). Console active en plus : connexion
 * par code d'autorisation, session et jeton CSRF ({@link ConsoleLogin}, §4). Coupée
 * ({@code ostore.security.enabled=false}) : tout est ouvert, comme avant M5.
 *
 * <p>Restent publics : la description OpenAPI (le contrat n'est pas un secret) et les fichiers de la console, qui ne
 * contiennent aucune donnée. Les refus ({@code 401}, {@code 403}) sont écrits par les composants de l'adaptateur REST,
 * reçus par leur seul type Spring Security.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityConfiguration.class);

    @Bean
    SecurityFilterChain ostoreSecurityFilterChain(
            HttpSecurity http,
            SecurityProperties properties,
            @Value("${ostore.console.enabled:false}") boolean consoleEnabled,
            ObjectProvider<JwtDecoder> jwtDecoders,
            ObjectProvider<OpaqueTokenIntrospector> introspectors,
            ObjectProvider<ClientRegistrationRepository> registrations,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler deniedHandler,
            Consumer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> routes) {
        // Les en-têtes de cache restent ceux d'OStore (contenus, console).
        http.headers(headers -> headers.cacheControl(cache -> cache.disable()));

        if (!properties.enabled()) {
            LOG.warn("Security disabled (ostore.security.enabled=false): the API is open to anyone who reaches it");
            statelessCallers(http);
            http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
            return http.build();
        }

        var rights = new ClaimRights(properties.authorities());
        var accessTokens = AccessTokens.of(properties.tokenType(), rights, jwtDecoders, introspectors);
        if (consoleEnabled) {
            ConsoleLogin.configure(
                    http,
                    ConsoleLogin.registrations(registrations),
                    new AccessTokenRights(rights, accessTokens.claims()),
                    entryPoint);
        } else {
            statelessCallers(http);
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
                    accessTokens.resourceServer().customize(server);
                });
        return http.build();
    }

    /**
     * Appelants sans état, seuls quand la console n'a pas de connexion : ni session, ni CSRF, ni déconnexion (la
     * déconnexion par défaut redirigerait vers une page {@code /login} absente).
     */
    private static void statelessCallers(HttpSecurity http) {
        http.csrf(csrf -> csrf.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }
}
