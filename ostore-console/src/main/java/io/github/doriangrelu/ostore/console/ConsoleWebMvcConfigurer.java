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
package io.github.doriangrelu.ostore.console;

import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Ressources statiques de la console, avec repli sur {@code index.html} pour les routes de la SPA.
 *
 * <ul>
 *   <li>Fichiers produits avec une empreinte dans leur nom ({@code _app/immutable/**}) : mis en cache un an, ils ne
 *       changent jamais sous le même nom.
 *   <li>Tout le reste, {@code index.html} et les routes de la SPA compris : revalidé à chaque fois, pour qu'une mise
 *       à jour d'OStore serve aussitôt la nouvelle console.
 * </ul>
 *
 * <p>La chaîne de résolution n'est pas mise en cache : avec le repli, chaque chemin inconnu y ajouterait une entrée.
 */
final class ConsoleWebMvcConfigurer implements WebMvcConfigurer {

    /** Chemin de la console, chemin de base de la SPA. */
    static final String PATH = "/console";

    /** Emplacement des fichiers produits par le build SvelteKit dans le jar. */
    static final String LOCATION = "classpath:/ostore-console/";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(PATH + "/_app/immutable/**")
                .addResourceLocations(LOCATION + "_app/immutable/")
                .setCacheControl(
                        CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable())
                .resourceChain(false);
        registry.addResourceHandler(PATH + "/**")
                .addResourceLocations(LOCATION)
                .setCacheControl(CacheControl.noCache())
                .resourceChain(false)
                .addResolver(new SpaFallbackResourceResolver());
    }

    /**
     * {@code /console} mène à {@code /console/} ; {@code /console/} affiche {@code index.html}, que le gestionnaire de
     * ressources ne sert pas pour un chemin vide.
     */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController(PATH, PATH + "/");
        registry.addViewController(PATH + "/").setViewName("forward:" + PATH + "/index.html");
    }
}
