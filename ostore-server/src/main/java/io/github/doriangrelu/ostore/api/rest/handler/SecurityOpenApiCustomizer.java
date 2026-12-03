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
package io.github.doriangrelu.ostore.api.rest.handler;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Sécurité dans la spécification OpenAPI (ADR-0008) : jeton {@code Bearer} exigé par toutes les opérations, refus
 * {@code 401} et {@code 403} décrits sur chacune. Appliqué avant {@link ProblemDetailOpenApiCustomizer}, qui décrit
 * ces refus comme des {@code ProblemDetail}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class SecurityOpenApiCustomizer implements OpenApiCustomizer {

    private static final String BEARER = "bearer";

    @Override
    public void customise(OpenAPI openApi) {
        openApi.getComponents()
                .addSecuritySchemes(
                        BEARER,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme(BEARER)
                                .description("OAuth2 access token, JWT or opaque depending on the configuration"));
        openApi.addSecurityItem(new SecurityRequirement().addList(BEARER));

        openApi.getPaths().values().stream()
                .flatMap(path -> path.readOperations().stream())
                .map(Operation::getResponses)
                .forEach(responses -> {
                    responses.putIfAbsent(
                            "401", new ApiResponse().description("UNAUTHENTICATED (missing or invalid token)"));
                    responses.putIfAbsent("403", new ApiResponse().description("ACCESS_DENIED (right missing)"));
                });
    }
}
