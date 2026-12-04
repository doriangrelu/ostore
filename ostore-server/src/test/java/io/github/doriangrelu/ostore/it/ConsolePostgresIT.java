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
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Console d'administration activée (ADR-0017) : servie sous /console, routes de la SPA comprises. */
class ConsolePostgresIT extends PostgresIntegrationTest {

    @DynamicPropertySource
    static void enableTheConsole(DynamicPropertyRegistry registry) {
        registry.add("ostore.console.enabled", () -> "true");
    }

    @Test
    void should_serve_the_console_and_its_routes() {
        // Then : la page d'accueil de la console est servie
        var home = rest().page("/console/");
        assertThat(home.getStatusCode().value()).isEqualTo(200);
        assertThat(home.getHeaders().getContentType()).isNotNull();
        assertThat(home.getHeaders().getContentType().isCompatibleWith(MediaType.TEXT_HTML))
                .isTrue();
        assertThat(home.getBody()).contains("<title>OStore — console</title>");

        // And : la page est revalidée à chaque fois, et protégée contre l'affichage dans un cadre
        assertThat(home.getHeaders().getCacheControl()).isEqualTo("no-cache");
        assertThat(home.getHeaders().getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(home.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");

        // And : la page porte sa politique de contenu, avec l'empreinte de son script de démarrage
        assertThat(home.getBody())
                .contains("<meta http-equiv=\"content-security-policy\"")
                .contains("script-src 'self' 'sha256-")
                .contains("object-src 'none'");

        // And : une route de la SPA, même avec un point (nom de bucket ou d'objet), reçoit la même page
        var route = rest().page("/console/buckets/invoices.2026/objects/report.pdf");
        assertThat(route.getStatusCode().value()).isEqualTo(200);
        assertThat(route.getBody()).isEqualTo(home.getBody());

        // And : un fichier du build est servi tel quel, mis en cache durablement (son nom porte son empreinte)
        var script = Pattern.compile("/console/_app/immutable/[^\"']+\\.js")
                .matcher(home.getBody())
                .results()
                .findFirst()
                .orElseThrow()
                .group();
        var asset = rest().page(script);
        assertThat(asset.getStatusCode().value()).isEqualTo(200);
        assertThat(asset.getHeaders().getCacheControl()).contains("immutable");

        // And : un fichier absent reste introuvable, et /console mène à /console/
        assertThat(rest().page("/console/_app/missing.js").getStatusCode().value())
                .isEqualTo(404);
        // (le client suit la redirection de /console vers /console/ et reçoit la page d'accueil)
        var root = rest().page("/console");
        assertThat(root.getStatusCode().value()).isEqualTo(200);
        assertThat(root.getBody()).isEqualTo(home.getBody());
    }
}
