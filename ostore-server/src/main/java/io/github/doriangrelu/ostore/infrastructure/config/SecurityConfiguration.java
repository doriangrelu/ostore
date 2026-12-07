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
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Chaînes de sécurité (ADR-0008). Sécurité active : jeton {@code Bearer} exigé, vérifié en JWT ou par introspection,
 * sans session ; droits tirés d'un claim du jeton et requis route par route (§3). Console active en plus : une seconde
 * chaîne, pour les requêtes sans jeton, connecte l'administrateur par code d'autorisation et garde sa session, protégée
 * par le jeton CSRF ({@link ConsoleLogin}, §4). Un appel porteur d'un jeton ne passe jamais par elle : ni session, ni
 * CSRF, ni droits de session. Sécurité coupée ({@code ostore.security.enabled=false}) : tout est ouvert, comme avant M5.
 *
 * <p>Restent publics : la description OpenAPI (le contrat n'est pas un secret), les fichiers de la console, qui ne
 * contiennent aucune donnée, et les sondes de santé d'Actuator, sans détail (ADR-0020) ; tout autre endpoint
 * d'Actuator qu'on exposerait est refusé à tous, même authentifié. Les refus ({@code 401}, {@code 403}) sont écrits par les composants de l'adaptateur REST,
 * reçus par leur seul type Spring Security.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityConfiguration.class);

    /** Requêtes porteuses d'un jeton {@code Bearer}, servies sans état par la chaîne de l'API. */
    private static final RequestMatcher BEARER_CALLS = request -> {
        var authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        return authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7);
    };

    @Bean
    @Order(1)
    SecurityFilterChain ostoreSecurityFilterChain(
            HttpSecurity http,
            SecurityProperties properties,
            @Value("${ostore.console.enabled:false}") boolean consoleEnabled,
            ObjectProvider<JwtDecoder> jwtDecoders,
            ObjectProvider<OpaqueTokenIntrospector> introspectors,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler deniedHandler,
            Consumer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> routes) {
        // Les en-têtes de cache restent ceux d'OStore (contenus, console) ; appelants sans état.
        http.headers(headers -> headers.cacheControl(cache -> cache.disable()))
                .csrf(csrf -> csrf.disable())
                // Pas de déconnexion par défaut : elle redirigerait vers une page /login absente.
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (!properties.enabled()) {
            LOG.warn("Security disabled (ostore.security.enabled=false): the API is open to anyone who reaches it");
            http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
            return http.build();
        }

        if (consoleEnabled) {
            // Les requêtes sans jeton vont à la chaîne de la console.
            http.securityMatcher(BEARER_CALLS);
        }
        var accessTokens = AccessTokens.of(
                properties.tokenType(), new ClaimRights(properties.authorities()), jwtDecoders, introspectors);
        authorize(http, entryPoint, deniedHandler, routes).oauth2ResourceServer(server -> {
            server.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler);
            accessTokens.resourceServer().customize(server);
        });
        return http.build();
    }

    @Bean
    @Order(2)
    @ConditionalOnExpression("${ostore.console.enabled:false} and ${ostore.security.enabled:true}")
    SecurityFilterChain ostoreConsoleSecurityFilterChain(
            HttpSecurity http,
            SecurityProperties properties,
            ObjectProvider<JwtDecoder> jwtDecoders,
            ObjectProvider<OpaqueTokenIntrospector> introspectors,
            ObjectProvider<ClientRegistrationRepository> registrations,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler deniedHandler,
            Consumer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> routes) {
        http.headers(headers -> headers.cacheControl(cache -> cache.disable()));

        var rights = new ClaimRights(properties.authorities());
        var accessTokens = AccessTokens.of(properties.tokenType(), rights, jwtDecoders, introspectors);
        ConsoleLogin.configure(
                http,
                ConsoleLogin.registrations(registrations),
                new AccessTokenRights(rights, accessTokens.claims()),
                entryPoint);
        authorize(http, entryPoint, deniedHandler, routes);
        return http.build();
    }

    /** Routes publiques, droit requis par route de l'API (adaptateur REST), puis authentification seule ailleurs. */
    private static HttpSecurity authorize(
            HttpSecurity http,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler deniedHandler,
            Consumer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> routes) {
        return http.authorizeHttpRequests(requests -> {
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                            .permitAll()
                            .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/console", "/console/**")
                            .permitAll()
                            // Défense en profondeur : un endpoint d'Actuator exposé autre que la santé (ajout à
                            // management.endpoints.web.exposure.include) est refusé à tous, jamais public.
                            .requestMatchers(EndpointRequest.toAnyEndpoint()
                                    .excluding(HealthEndpoint.class)
                                    .excludingLinks())
                            .denyAll()
                            // Sondes de santé (ADR-0020). Seul « health » est exposé par Actuator : le reste de
                            // /actuator, ouvert ici pour ne pas finir en 401 ou en redirection, tombe en 404.
                            .requestMatchers("/actuator", "/actuator/**")
                            .permitAll();
                    routes.accept(requests);
                    requests.anyRequest().authenticated();
                })
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler));
    }
}
