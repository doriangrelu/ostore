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
import java.time.Instant;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Purge asynchrone des blobs, préfixe {@code ostore.purge} (ADR-0006).
 *
 * @param interval délai entre deux passages du job (format ISO-8601, ex. {@code PT30S})
 * @param batchSize nombre de lignes de la file lues par lot
 * @param maxBackoff délai maximal avant une nouvelle tentative après échecs répétés
 * @param delay délai de grâce avant la purge d'un blob remplacé ou supprimé, pour les lectures en cours
 * @param orphanDelay délai avant la purge d'un blob dont l'objet n'a jamais été enregistré (arrêt du serveur
 *     pendant un dépôt) ; plus long que le plus long dépôt possible, faute de quoi un dépôt trop long échoue
 */
@ConfigurationProperties("ostore.purge")
public record PurgeProperties(
        @DefaultValue("PT30S") Duration interval,
        @DefaultValue("100") int batchSize,
        @DefaultValue("PT1H") Duration maxBackoff,
        @DefaultValue("PT1M") Duration delay,
        @DefaultValue("PT24H") Duration orphanDelay) {

    public PurgeProperties {
        if (delay.isNegative() || orphanDelay.isNegative()) {
            throw new IllegalArgumentException(
                    "ostore.purge.delay and ostore.purge.orphan-delay must not be negative, got %s and %s"
                            .formatted(delay, orphanDelay));
        }
    }

    /** Échéance d'une purge planifiée maintenant : après le délai de grâce. */
    public Instant scheduledPurgeAt(Instant now) {
        return now.plus(delay);
    }
}
