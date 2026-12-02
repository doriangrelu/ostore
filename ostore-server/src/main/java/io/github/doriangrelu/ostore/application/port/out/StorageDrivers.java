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
package io.github.doriangrelu.ostore.application.port.out;

import io.github.doriangrelu.ostore.domain.exception.StorageDriverNotFoundException;
import io.github.doriangrelu.ostore.driver.spi.StorageDriver;
import io.github.doriangrelu.ostore.driver.spi.layout.BlobPathLayout;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Instances de drivers configurées, avec leur stratégie de chemins. */
public interface StorageDrivers {

    /**
     * Driver d'une instance.
     *
     * @throws StorageDriverNotFoundException si l'instance n'est pas configurée
     */
    StorageDriver driver(String driverId);

    /**
     * Stratégie de chemins d'une instance : celle de la configuration, sinon celle recommandée par le driver.
     *
     * @throws StorageDriverNotFoundException si l'instance n'est pas configurée
     */
    BlobPathLayout layout(String driverId);

    /** Instances configurées, triées par identifiant. */
    List<DriverInstance> instances();

    /**
     * Stratégie des nouveaux blobs d'un bucket : celle demandée, sinon celle de l'instance. Une stratégie demandée
     * qui n'est plus disponible (retirée du classpath) cède la place à celle de l'instance.
     *
     * @param layout stratégie fixée sur le bucket ; {@code null} = celle de l'instance
     */
    BlobPathLayout layoutFor(String driverId, @Nullable String layout);

    /** Stratégie de chemins de ce nom, vide si elle n'est pas disponible. */
    Optional<BlobPathLayout> layoutNamed(String name);

    /** Stratégies de chemins disponibles, triées par nom. */
    List<PathLayout> layouts();

    /** Type d'une instance, vide si elle n'est pas configurée. */
    Optional<String> typeOf(String driverId);
}
