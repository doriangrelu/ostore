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

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Migration des blobs vers les réglages de stockage de leur bucket, préfixe {@code ostore.migration} (ADR-0019 §3).
 *
 * @param interval délai entre deux passages du job (format ISO-8601, ex. {@code PT30S})
 * @param batchSize nombre de lignes de la file lues par lot
 * @param maxAttempts nombre d'échecs au-delà duquel un blob n'est plus déplacé (il reste lisible à son ancien chemin)
 * @param maxBackoff délai maximal avant une nouvelle tentative après échecs répétés
 * @param postponeDelay délai avant de revoir un objet engagé dans une transaction ouverte
 * @param lease durée de réservation d'un blob par une instance : plus longue que la copie du plus gros blob,
 *     faute de quoi une autre instance le copie aussi (sans dommage : la première copie enregistrée l'emporte)
 */
@ConfigurationProperties("ostore.migration")
public record MigrationProperties(
        @DefaultValue("PT30S") Duration interval,
        @DefaultValue("100") int batchSize,
        @DefaultValue("5") int maxAttempts,
        @DefaultValue("PT1H") Duration maxBackoff,
        @DefaultValue("PT1M") Duration postponeDelay,
        @DefaultValue("PT15M") Duration lease) {

    public MigrationProperties {
        if (batchSize < 1 || maxAttempts < 1) {
            throw new IllegalArgumentException(
                    "ostore.migration.batch-size and ostore.migration.max-attempts must be positive, got %d and %d"
                            .formatted(batchSize, maxAttempts));
        }
    }
}
