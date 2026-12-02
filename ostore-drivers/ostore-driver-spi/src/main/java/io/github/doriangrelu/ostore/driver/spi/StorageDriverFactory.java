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
package io.github.doriangrelu.ostore.driver.spi;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Fabrique d'instances d'un type de driver, découverte par {@link java.util.ServiceLoader}.
 *
 * <p>Déclarée dans {@code META-INF/services/io.github.doriangrelu.ostore.driver.spi.StorageDriverFactory}.
 * Le serveur crée une instance par entrée {@code ostore.storage.drivers.<id>} dont le {@code type}
 * correspond à {@link #type()}.
 */
public interface StorageDriverFactory {

    /** Type de driver (ex. {@code filesystem}, {@code s3}). */
    String type();

    /**
     * Crée une instance configurée.
     *
     * @param id identifiant de l'instance
     * @param properties propriétés propres au type (ex. {@code root} pour {@code filesystem})
     * @throws IllegalArgumentException si une propriété est absente ou invalide
     */
    StorageDriver create(String id, Map<String, String> properties);

    /** Ce que fait ce type de driver, en une ou deux phrases (anglais, comme l'API), pour la console. */
    default String description() {
        return "";
    }

    /**
     * Propriétés d'une instance que l'on peut montrer (ADR-0019 §1) : liste blanche explicite, jamais
     * d'identifiant ni de secret. Par défaut, aucune.
     *
     * @param properties propriétés de l'instance, telles que configurées
     */
    default Map<String, String> publicProperties(Map<String, String> properties) {
        return Map.of();
    }

    /**
     * Aide pour {@link #publicProperties} : les propriétés nommées qui sont renseignées, dans l'ordre donné.
     *
     * @param properties propriétés de l'instance
     * @param names noms des propriétés montrables
     */
    static Map<String, String> shown(Map<String, String> properties, String... names) {
        var shown = new LinkedHashMap<String, String>();
        for (var name : names) {
            var value = properties.get(name);
            if (value != null && !value.isBlank()) {
                shown.put(name, value);
            }
        }
        return Collections.unmodifiableMap(shown);
    }

    /**
     * Aide pour {@link #publicProperties} : une adresse sans sa partie utilisateur ({@code user:pass@}), qui peut
     * porter des identifiants. Une valeur qui n'est pas une URI est rendue telle quelle.
     */
    static String withoutUserInfo(String address) {
        try {
            var uri = new URI(address);
            if (uri.getUserInfo() == null) {
                return address;
            }
            return new URI(
                            uri.getScheme(),
                            null,
                            uri.getHost(),
                            uri.getPort(),
                            uri.getPath(),
                            uri.getQuery(),
                            uri.getFragment())
                    .toString();
        } catch (URISyntaxException e) {
            // Pas une URI : rien à retirer, le driver la refusera de toute façon au démarrage.
            return address;
        }
    }
}
