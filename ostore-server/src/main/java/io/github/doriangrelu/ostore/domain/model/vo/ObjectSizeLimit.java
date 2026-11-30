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

import io.github.doriangrelu.ostore.domain.exception.ObjectTooLargeException;

/**
 * Taille maximale d'un objet, en octets (ADR-0018) : vérifiée avant d'écrire un dépôt, un remplacement ou une
 * copie, sur la taille annoncée ou celle de la source.
 *
 * @param maxBytes taille maximale, strictement positive
 */
public record ObjectSizeLimit(long maxBytes) {

    public ObjectSizeLimit {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maximum object size must be positive");
        }
    }

    /**
     * @throws ObjectTooLargeException si {@code size} dépasse la taille maximale
     */
    public void check(long size) {
        if (size > maxBytes) {
            throw new ObjectTooLargeException(size, maxBytes);
        }
    }
}
