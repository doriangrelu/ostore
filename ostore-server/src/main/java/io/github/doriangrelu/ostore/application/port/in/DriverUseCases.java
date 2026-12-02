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
package io.github.doriangrelu.ostore.application.port.in;

import io.github.doriangrelu.ostore.application.port.out.PathLayout;
import io.github.doriangrelu.ostore.application.result.DriverDescription;
import io.github.doriangrelu.ostore.domain.exception.DriverNotFoundException;
import java.util.List;
import java.util.Optional;

/** Instances de drivers de stockage configurées et stratégies de chemins disponibles (ADR-0019 §1). */
public interface DriverUseCases {

    /** Instances configurées, triées par identifiant. */
    List<DriverDescription> list();

    /**
     * Une instance configurée.
     *
     * @throws DriverNotFoundException si aucune instance ne porte cet identifiant
     */
    DriverDescription get(String driverId);

    /**
     * Type d'une instance ; vide si elle n'est plus configurée (driver retiré de la configuration après la
     * création de ses buckets) : ces buckets restent listés, seules leurs opérations sur les objets échouent.
     */
    Optional<String> typeOf(String driverId);

    /** Stratégie de chemins d'une instance ; vide si elle n'est plus configurée. */
    Optional<String> layoutOf(String driverId);

    /** Vrai si une stratégie de chemins de ce nom est disponible. */
    boolean isLayoutAvailable(String name);

    /** Stratégies de chemins disponibles, triées par nom. */
    List<PathLayout> layouts();
}
