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
package io.github.doriangrelu.ostore.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Instance de driver de stockage configurée (ADR-0019 §1). Seules les propriétés que le driver déclare montrables
 * sont exposées : jamais d'identifiants ni de secret.
 *
 * @param id identifiant de l'instance dans la configuration ({@code ostore.storage.drivers.<id>})
 * @param type type de driver (ex. {@code filesystem}, {@code s3})
 * @param isDefault vrai pour l'instance attribuée aux buckets créés sans driver
 * @param description ce que fait ce type de driver
 * @param defaultLayout stratégie de chemins de l'instance
 * @param publicProperties propriétés montrables de l'instance (racine, endpoint, bucket S3…)
 * @param bucketCount nombre de buckets stockés par cette instance
 */
@Schema(description = "Configured storage driver instance")
public record DriverResponse(
        @Schema(description = "Instance identifier, to choose it when creating a bucket", example = "local")
        String id,

        @Schema(description = "Driver type", example = "filesystem")
        String type,

        @Schema(description = "True for the instance used by buckets created without a driver")
        boolean isDefault,

        @Schema(description = "What this type of driver does")
        String description,

        @Schema(description = "Path layout of the instance", example = "date")
        String defaultLayout,

        @Schema(description = "Instance settings that can be shown (never credentials)")
        Map<String, String> publicProperties,

        @Schema(description = "Number of buckets stored by this instance")
        long bucketCount) {

    public DriverResponse {
        // Ordre déclaré par le driver conservé (Map.copyOf le perdrait).
        publicProperties = publicProperties == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(publicProperties));
    }
}
