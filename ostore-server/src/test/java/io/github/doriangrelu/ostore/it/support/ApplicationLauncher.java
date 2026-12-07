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
package io.github.doriangrelu.ostore.it.support;

import io.github.doriangrelu.ostore.OStoreApplication;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;

/**
 * Démarre l'application OStore complète hors du cadre de test de Spring, sur une base préparée à part : chaque appel
 * a son propre contexte, et un échec de démarrage remonte tel quel à l'appelant.
 *
 * <p>Les classes des TI ({@code io.github.doriangrelu.ostore.it}) sont exclues du scan de composants, comme le fait
 * {@code @SpringBootTest} : ni conteneur ni doublure de test n'entre dans le contexte. Sécurité coupée, port aléatoire,
 * blobs dans {@code target/it-storage}.
 */
public final class ApplicationLauncher {

    private ApplicationLauncher() {}

    /**
     * Démarre l'application sur la base donnée.
     *
     * @param jdbcUrl URL JDBC de la source de données
     * @param username compte de la source de données
     * @param password mot de passe du compte
     * @param properties propriétés supplémentaires ({@code clé=valeur}), qui l'emportent sur celles par défaut ;
     *     passées comme arguments de ligne de commande, elles priment aussi sur {@code application.yml}
     * @return le contexte démarré, à fermer par l'appelant
     */
    public static ConfigurableApplicationContext start(
            String jdbcUrl, String username, String password, String... properties) {
        List<String> all = new ArrayList<>(List.of(
                "spring.datasource.url=" + jdbcUrl,
                "spring.datasource.username=" + username,
                "spring.datasource.password=" + password,
                "server.port=0",
                "ostore.security.enabled=false",
                "ostore.storage.drivers.local.properties.root=target/it-storage"));
        all.addAll(List.of(properties));
        return new SpringApplicationBuilder(OStoreApplication.class)
                .initializers(context -> context.getBeanFactory()
                        .registerSingleton(IntegrationTestClasses.class.getName(), new IntegrationTestClasses()))
                .run(all.stream().map("--"::concat).toArray(String[]::new));
    }

    /**
     * URL de l'API du contexte démarré.
     *
     * @param context contexte rendu par {@link #start}
     * @return {@code http://127.0.0.1:<port>} (sécurité coupée, le serveur n'écoute que sur 127.0.0.1)
     */
    public static String baseUrl(ConfigurableApplicationContext context) {
        return "http://127.0.0.1:"
                + ((WebServerApplicationContext) context).getWebServer().getPort();
    }

    /** Exclut du scan les classes des TI (conteneurs, doublures). */
    private static final class IntegrationTestClasses extends TypeExcludeFilter {

        private static final String PACKAGE = "io.github.doriangrelu.ostore.it.";

        @Override
        public boolean match(MetadataReader metadataReader, MetadataReaderFactory metadataReaderFactory) {
            return metadataReader.getClassMetadata().getClassName().startsWith(PACKAGE);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof IntegrationTestClasses;
        }

        @Override
        public int hashCode() {
            return IntegrationTestClasses.class.hashCode();
        }
    }
}
