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

import io.github.doriangrelu.ostore.contract.error.ErrorCode;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.Arrays;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * Description des erreurs dans la spécification OpenAPI (ADR-0003).
 *
 * <p>Le contrat ne déclare que le code HTTP et la description des erreurs : springdoc leur prêterait le schéma de la
 * réponse de succès. Toute réponse 4xx ou 5xx est donc décrite comme un {@code ProblemDetail} (RFC 9457) portant son
 * {@link ErrorCode}, tel que le renvoie l'API. Toute opération peut aussi échouer sur le serveur ({@code STORAGE_ERROR},
 * {@code INTERNAL_ERROR}) : une réponse 500 est ajoutée à chacune. Pendant documentaire de
 * {@link RestExceptionHandler}.
 */
@Component
class ProblemDetailOpenApiCustomizer implements OpenApiCustomizer {

    private static final String PROBLEM_DETAIL = "ProblemDetail";

    private static final String PROBLEM_DETAIL_REF = Components.COMPONENTS_SCHEMAS_REF + PROBLEM_DETAIL;

    private static final String INTERNAL_ERROR = "500";

    @Override
    public void customise(OpenAPI openApi) {
        openApi.getComponents().addSchemas(PROBLEM_DETAIL, problemDetailSchema());

        var responses = openApi.getPaths().values().stream()
                .flatMap(path -> path.readOperations().stream())
                .map(Operation::getResponses)
                .toList();

        responses.forEach(declared -> declared.putIfAbsent(
                INTERNAL_ERROR, new ApiResponse().description("STORAGE_ERROR, INTERNAL_ERROR (retry later)")));

        responses.stream()
                .flatMap(declared -> declared.entrySet().stream())
                .filter(response -> isError(response.getKey()))
                .forEach(response -> describeAsProblem(response.getValue()));
    }

    private static boolean isError(String responseCode) {
        return responseCode.startsWith("4") || responseCode.startsWith("5");
    }

    private static void describeAsProblem(ApiResponse response) {
        var media = new io.swagger.v3.oas.models.media.MediaType().schema(new Schema<>().$ref(PROBLEM_DETAIL_REF));
        response.setContent(new Content().addMediaType(MediaType.APPLICATION_PROBLEM_JSON_VALUE, media));
    }

    private static Schema<?> problemDetailSchema() {
        List<String> codes = Arrays.stream(ErrorCode.values()).map(Enum::name).toList();
        var code = new StringSchema().description("OStore error code, absent on a request rejected by the framework");
        code.setEnum(codes);
        return new ObjectSchema()
                .description("Error (RFC 9457 problem detail)")
                .addProperty("type", new StringSchema().format("uri"))
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema().description("HTTP status"))
                .addProperty("detail", new StringSchema().description("Human-readable explanation"))
                .addProperty("instance", new StringSchema().format("uri"))
                .addProperty(ErrorCode.PROPERTY, code)
                .addProperty(
                        "transactionStatus",
                        new StringSchema().description("Status of the closed transaction, on TRANSACTION_CLOSED"))
                .additionalProperties(Boolean.TRUE);
    }
}
