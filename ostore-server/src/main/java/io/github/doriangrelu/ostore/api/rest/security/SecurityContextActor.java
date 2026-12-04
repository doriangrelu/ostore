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
package io.github.doriangrelu.ostore.api.rest.security;

import io.github.doriangrelu.ostore.application.port.out.CurrentActor;
import io.github.doriangrelu.ostore.domain.model.vo.Actor;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.server.resource.authentication.AbstractOAuth2TokenAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Appelant tiré du contexte de sécurité : sujet = nom de l'authentification (sujet du jeton, ou de l'administrateur
 * connecté à la console) ; nom lisible = {@code preferred_username} s'il existe. Seule source de cette règle, reprise
 * par {@code GET /me}.
 */
@Component
public final class SecurityContextActor implements CurrentActor {

    private static final String PREFERRED_USERNAME = "preferred_username";

    @Override
    public Optional<Actor> get() {
        return actorOf(SecurityContextHolder.getContext().getAuthentication());
    }

    /** Acteur d'une authentification ; vide si elle est absente, anonyme ou sans sujet. */
    public static Optional<Actor> actorOf(@Nullable Authentication authentication) {
        if (authentication == null
                || authentication instanceof AnonymousAuthenticationToken
                || authentication.getName() == null
                || authentication.getName().isBlank()) {
            return Optional.empty();
        }
        var sub = authentication.getName();
        return Optional.of(new Actor(sub, displayNameOf(authentication, sub)));
    }

    private static String displayNameOf(Authentication authentication, String sub) {
        if (authentication instanceof AbstractOAuth2TokenAuthenticationToken<?> token
                && token.getTokenAttributes().get(PREFERRED_USERNAME) instanceof String username) {
            return username;
        }
        // Administrateur connecté à la console (ADR-0008 §4)
        if (authentication.getPrincipal() instanceof OidcUser user && user.getPreferredUsername() != null) {
            return user.getPreferredUsername();
        }
        return sub;
    }
}
