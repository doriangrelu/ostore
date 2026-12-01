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
            Files.writeString(
                    CONSOLE_SPECIFICATION, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(published) + "\n");
        }

        assertThat(JSON.readTree(Files.readString(CONSOLE_SPECIFICATION)))
                .as("the console specification is outdated: rerun OpenApiIT with %s=true", UPDATE)
                .isEqualTo(published);
    }

    @Test
    void should_not_serve_the_console_by_default() {
        // La console est désactivée par défaut (ADR-0017) : /console n'existe pas
        assertThat(rest().page("/console/").getStatusCode().value()).isEqualTo(404);
    }

    /** Sans la liste des serveurs, qui porte le port aléatoire du test. */
    private static JsonNode withoutServers(String specification) {
        var tree = (ObjectNode) JSON.readTree(specification);
        tree.remove("servers");
        return tree;
    }
}
