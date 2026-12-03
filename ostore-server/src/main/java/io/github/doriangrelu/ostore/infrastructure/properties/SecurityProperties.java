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
package io.github.doriangrelu.ostore.infrastructure.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sécurité de l'API, préfixe {@code ostore.security} (ADR-0008). Les adresses du fournisseur et les identifiants
 * d'introspection restent les propriétés de Spring Boot ({@code spring.security.oauth2.resourceserver.*}).
 *
 * @param enabled {@code false} : API ouverte à quiconque l'atteint, pour le développement seulement
 * @param tokenType jetons JWT vérifiés par signature, ou opaques vérifiés par introspection
 * @param authorities où lire les droits dans le jeton
 */
@ConfigurationProperties("ostore.security")
public record SecurityProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("jwt") TokenType tokenType,
        @DefaultValue Authorities authorities) {

    /** Vérification des jetons. */
    public enum TokenType {
        JWT,
        OPAQUE
    }

    /**
     * Droits tirés d'un claim du jeton (ADR-0008 §3).
     *
     * @param claim chemin du claim, segments séparés par des points (ex. {@code realm_access.roles})
     * @param read valeur qui donne le droit de lecture
     * @param write valeur qui donne le droit d'écriture
     * @param admin valeur qui donne le droit d'administration
     */
    public record Authorities(
            @DefaultValue("scope") String claim,
            @DefaultValue("ostore.read") String read,
            @DefaultValue("ostore.write") String write,
            @DefaultValue("ostore.admin") String admin) {

        private static final String PREFIX = "ostore.security.authorities.";

        /**
         * Refuse au démarrage une valeur vide (elle accorderait le droit à un claim vide) et une même valeur pour deux
         * droits (le droit accordé serait ambigu).
         */
        public Authorities {
            requireText("claim", claim);
            requireText("read", read);
            requireText("write", write);
            requireText("admin", admin);
            requireDistinct("read", read, "write", write);
            requireDistinct("read", read, "admin", admin);
            requireDistinct("write", write, "admin", admin);
        }

        private static void requireText(String name, String value) {
            if (value.isBlank()) {
                throw new IllegalArgumentException(PREFIX + name + " must not be blank");
            }
        }

        private static void requireDistinct(String name, String value, String otherName, String otherValue) {
            if (value.equals(otherValue)) {
                throw new IllegalArgumentException(
                        PREFIX + name + " and " + PREFIX + otherName + " must differ, both are '" + value + "'");
            }
        }
    }
}
