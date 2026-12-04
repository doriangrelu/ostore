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
package io.github.doriangrelu.ostore.it;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** La spécification OpenAPI est générée depuis le contrat et ne décrit que l'API REST (ADR-0003). */
class OpenApiIT extends PostgresIntegrationTest {

    /** Spécification versionnée dans la console, dont le client TypeScript est généré (ADR-0017 §1). */
    private static final Path CONSOLE_SPECIFICATION =
            Path.of("..", "ostore-console", "src", "main", "frontend", "openapi", "ostore.json");

    /** Variable d'environnement qui régénère la spécification versionnée au lieu de la comparer. */
    private static final String UPDATE = "OSTORE_OPENAPI_UPDATE";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void should_publish_openapi_generated_from_the_contract() {
        var openApi = rest().openApiDocument();

        assertThat(openApi)
                .contains("\"/api/v1/buckets\"", "\"/api/v1/buckets/{name}\"")
                .contains("INVALID_BUCKET_NAME", "BUCKET_ALREADY_EXISTS")
                .doesNotContain("\"/s3");
    }

    /**
     * La console est typée contre une copie de la spécification : elle doit suivre le contrat. Après un changement
     * du contrat, régénérer la copie avec {@code OSTORE_OPENAPI_UPDATE=true} (voir CLAUDE.md, « Commandes »).
     */
    @Test
    void should_match_the_specification_versioned_in_the_console() throws IOException {
        var published = withoutServers(rest().openApiDocument());

        if (Boolean.parseBoolean(System.getenv(UPDATE))) {
            Files.createDirectories(CONSOLE_SPECIFICATION.getParent());
            // Fins de ligne LF quel que soit le système, comme le reste du dépôt.
            var text = JSON.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(published)
                    .replace("\r\n", "\n");
            Files.writeString(CONSOLE_SPECIFICATION, text + "\n");
        }

        assertThat(JSON.readTree(Files.readString(CONSOLE_SPECIFICATION)))
                .as("the console specification is outdated: rerun OpenApiIT with %s=true", UPDATE)
                .isEqualTo(published);
    }

    /** Chaque opération décrit sa réponse de succès : sans elle, un client généré ne sait pas typer la réponse. */
    @Test
    void should_describe_a_success_response_for_every_operation() {
        operations(JSON.readTree(rest().openApiDocument()))
                .forEach((operation, responses) -> assertThat(responses.propertyNames())
                        .as("success response of %s", operation)
                        .anyMatch(code -> code.startsWith("2")));
    }

    /** Une erreur est un ProblemDetail (RFC 9457) portant son code, jamais le schéma de la réponse de succès. */
    @Test
    void should_describe_errors_as_problem_details() {
        var specification = JSON.readTree(rest().openApiDocument());

        assertThat(specification
                        .at("/components/schemas/ProblemDetail/properties/code/enum")
                        .isArray())
                .as("error codes listed in the ProblemDetail schema")
                .isTrue();
        operations(specification).forEach((operation, responses) -> assertThat(responses.has("500"))
                .as("internal error (STORAGE_ERROR, INTERNAL_ERROR) described on %s", operation)
                .isTrue());
        operations(specification).forEach((operation, responses) -> responses.properties().stream()
                .filter(response ->
                        response.getKey().startsWith("4") || response.getKey().startsWith("5"))
                .forEach(response -> assertThat(response.getValue()
                                .at("/content/application~1problem+json/schema/$ref")
                                .asString())
                        .as("error %s of %s", response.getKey(), operation)
                        .isEqualTo("#/components/schemas/ProblemDetail")));
    }

    /** Sécurité active par défaut (ADR-0008) : jeton Bearer déclaré, refus 401 et 403 décrits sur chaque opération. */
    @Test
    void should_describe_the_bearer_token_security() {
        var specification = JSON.readTree(rest().openApiDocument());

        assertThat(specification.at("/components/securitySchemes/bearer/scheme").asString())
                .isEqualTo("bearer");
        assertThat(specification.at("/security/0/bearer").isArray()).isTrue();
        operations(specification).forEach((operation, responses) -> assertThat(responses.propertyNames())
                .as("security refusals of %s", operation)
                .contains("401", "403"));
    }

    /**
     * Un client généré nomme ses méthodes d'après les {@code operationId} : ajouter une opération ne doit pas renommer
     * les existantes. Springdoc suffixe ({@code _1}, {@code _2}…) les noms de méthode Java en double, dans l'ordre de
     * découverte : les opérations des envois portent donc des identifiants propres.
     */
    @Test
    void should_keep_the_operation_ids_of_existing_operations() {
        var ids = operationIds(JSON.readTree(rest().openApiDocument()));

        assertThat(ids)
                .containsEntry("GET /api/v1/transactions/{id}", "get")
                .containsEntry("GET /api/v1/drivers/{id}", "get_1")
                .containsEntry("GET /api/v1/buckets/{name}", "get_2")
                .containsEntry("POST /api/v1/buckets/{bucket}/uploads", "startUpload")
                .containsEntry("POST /api/v1/objects/{id}/uploads", "startReplacementUpload")
                .containsEntry("PUT /api/v1/uploads/{uploadId}/parts/{partNumber}", "putUploadPart")
                .containsEntry("GET /api/v1/uploads/{uploadId}", "getUpload")
                .containsEntry("POST /api/v1/uploads/{uploadId}/complete", "completeUpload")
                .containsEntry("DELETE /api/v1/uploads/{uploadId}", "abortUpload");
    }

    @Test
    void should_not_serve_the_console_by_default() {
        // La console est désactivée par défaut (ADR-0017) : /console n'existe pas
        assertThat(rest().page("/console/").getStatusCode().value()).isEqualTo(404);
    }

    /** Réponses de chaque opération, indexées par « MÉTHODE chemin ». */
    private static Map<String, JsonNode> operations(JsonNode specification) {
        var operations = new TreeMap<String, JsonNode>();
        specification.get("paths").properties().forEach(path -> path.getValue()
                .properties()
                .forEach(method -> operations.put(
                        method.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey(),
                        method.getValue().get("responses"))));
        return operations;
    }

    /** Identifiant de chaque opération, indexé par « MÉTHODE chemin ». */
    private static Map<String, String> operationIds(JsonNode specification) {
        var ids = new TreeMap<String, String>();
        specification.get("paths").properties().forEach(path -> path.getValue()
                .properties()
                .forEach(method -> ids.put(
                        method.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey(),
                        method.getValue().get("operationId").asString())));
        return ids;
    }

    /** Sans la liste des serveurs, qui porte le port aléatoire du test. */
    private static JsonNode withoutServers(String specification) {
        var tree = (ObjectNode) JSON.readTree(specification);
        tree.remove("servers");
        return tree;
    }
}
