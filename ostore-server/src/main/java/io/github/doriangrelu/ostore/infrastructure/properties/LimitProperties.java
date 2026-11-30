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
import org.springframework.util.unit.DataSize;

/**
 * Limites des objets, préfixe {@code ostore.limits} (ADR-0018).
 *
 * @param maxObjectSize taille maximale d'un objet (ex. {@code 10GB}, en unités binaires)
 */
@ConfigurationProperties("ostore.limits")
public record LimitProperties(@DefaultValue("10GB") DataSize maxObjectSize) {

    public LimitProperties {
        if (maxObjectSize.toBytes() <= 0) {
            throw new IllegalArgumentException("ostore.limits.max-object-size must be positive, got " + maxObjectSize);
        }
    }
}
