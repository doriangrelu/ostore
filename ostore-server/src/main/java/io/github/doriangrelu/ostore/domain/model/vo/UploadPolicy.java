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
package io.github.doriangrelu.ostore.domain.model.vo;

import io.github.doriangrelu.ostore.domain.exception.MultipartDisabledException;
import java.time.Duration;
import java.util.Objects;

/**
 * Réglages des envois en plusieurs parties (ADR-0010).
 *
 * @param enabled envois en plusieurs parties acceptés
 * @param defaultTtl durée de la transaction interne d'un envoi sans en-tête transactionnel
 * @param minPartSize taille minimale de chaque partie sauf la dernière, en octets
 */
public record UploadPolicy(boolean enabled, Duration defaultTtl, long minPartSize) {

    public UploadPolicy {
        Objects.requireNonNull(defaultTtl, "defaultTtl");
        if (defaultTtl.isNegative() || defaultTtl.isZero()) {
            throw new IllegalArgumentException("default TTL of an upload must be positive");
        }
        if (minPartSize <= 0) {
            throw new IllegalArgumentException("minimum part size must be positive");
        }
    }

    /**
     * @throws MultipartDisabledException si les envois en plusieurs parties sont désactivés
     */
    public void ensureEnabled() {
        if (!enabled) {
            throw new MultipartDisabledException();
        }
    }
}
