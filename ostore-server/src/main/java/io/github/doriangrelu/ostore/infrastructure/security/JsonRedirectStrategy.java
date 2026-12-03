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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.security.web.RedirectStrategy;
import tools.jackson.databind.json.JsonMapper;

/**
 * Redirection donnée à la console plutôt qu'exécutée : {@code 200 {"redirect": "<adresse>"}}. La console se
 * déconnecte par un appel {@code fetch}, qui ne peut pas suivre une redirection vers le fournisseur d'identité ; elle
 * navigue elle-même vers l'adresse reçue (ADR-0008 §4).
 */
public final class JsonRedirectStrategy implements RedirectStrategy {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override
    public void sendRedirect(HttpServletRequest request, HttpServletResponse response, String url) throws IOException {
        var target = url.startsWith("/") ? request.getContextPath() + url : url;
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        JSON.writeValue(response.getOutputStream(), Map.of("redirect", target));
    }
}
