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

import io.github.doriangrelu.ostore.infrastructure.security.AccessTokenRights;
import io.github.doriangrelu.ostore.infrastructure.security.JsonRedirectStrategy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;

/**
 * Connexion à la console par code d'autorisation (ADR-0008 §4) : chaîne des requêtes sans jeton {@code Bearer}, quand
 * la console et la sécurité sont actives ({@link SecurityConfiguration}).
 *
 * <ul>
 *   <li>Connexion : {@value #LOGIN} (code d'autorisation + PKCE), retour sur {@value #HOME} ; un échec répond
 *       {@code 401}, jamais une redirection qui bouclerait.
 *   <li>Session créée à la connexion seulement ; ses appels à l'API exigent le jeton CSRF (cookie {@code XSRF-TOKEN},
 *       en-tête {@code X-XSRF-TOKEN}).
 *   <li>Déconnexion : {@code POST} {@value #LOGOUT}, chez le fournisseur aussi s'il la propose ; la réponse donne à la
 *       console l'adresse où aller.
 * </ul>
 */
final class ConsoleLogin {

    /** Enregistrement du client de la console ({@code spring.security.oauth2.client.registration.<id>}). */
    static final String REGISTRATION = "ostore-console";

    static final String LOGIN =
            OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI + "/" + REGISTRATION;

    static final String LOGOUT = "/console/logout";

    static final String HOME = "/console/";

    private ConsoleLogin() {}

    /** Enregistrements des clients OAuth2 ; sans celui de la console, le démarrage échoue. */
    static ClientRegistrationRepository registrations(ObjectProvider<ClientRegistrationRepository> repositories) {
        var registrations = repositories.getIfAvailable();
        if (registrations == null || registrations.findByRegistrationId(REGISTRATION) == null) {
            throw new IllegalStateException("ostore.console.enabled=true with security on requires the client "
                    + "registration spring.security.oauth2.client.registration." + REGISTRATION
                    + " (client-id, client-secret, provider) (or set ostore.console.enabled=false)");
        }
        return registrations;
    }

    static void configure(
            HttpSecurity http,
            ClientRegistrationRepository registrations,
            AccessTokenRights users,
            AuthenticationEntryPoint entryPoint) {
        var authorizationRequests = new DefaultOAuth2AuthorizationRequestResolver(
                registrations, OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
        authorizationRequests.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());

        // Mode SPA : jeton lu dans le cookie XSRF-TOKEN, renvoyé dans l'en-tête X-XSRF-TOKEN.
        http.csrf(csrf -> csrf.spa())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                // Aucune requête à rejouer après la connexion (retour toujours sur la console) : un appel anonyme
                // ne crée pas de session.
                .requestCache(cache -> cache.disable())
                .oauth2Login(login -> login.loginPage(LOGIN)
                        .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(authorizationRequests))
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(users))
                        .defaultSuccessUrl(HOME, true)
                        .failureHandler(new AuthenticationEntryPointFailureHandler(entryPoint)))
                .logout(logout -> logout.logoutUrl(LOGOUT).logoutSuccessHandler(logoutSuccess(registrations)));
    }

    private static OidcClientInitiatedLogoutSuccessHandler logoutSuccess(ClientRegistrationRepository registrations) {
        var handler = new OidcClientInitiatedLogoutSuccessHandler(registrations);
        handler.setPostLogoutRedirectUri("{baseUrl}" + HOME);
        handler.setDefaultTargetUrl(HOME);
        handler.setRedirectStrategy(new JsonRedirectStrategy());
        return handler;
    }
}
