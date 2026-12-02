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

/**
 * Instance de driver de stockage configurée. Jamais ses propriétés (racine, endpoint, identifiants) : seulement de
 * quoi la désigner.
 *
 * @param id identifiant de l'instance dans la configuration ({@code ostore.storage.drivers.<id>})
 * @param type type de driver (ex. {@code filesystem}, {@code s3})
 * @param isDefault vrai pour l'instance attribuée aux buckets créés sans driver
 */
@Schema(description = "Configured storage driver instance")
public record DriverResponse(
        @Schema(description = "Instance identifier, to choose it when creating a bucket", example = "local")
        String id,

        @Schema(description = "Driver type", example = "filesystem")
        String type,

        @Schema(description = "True for the instance used by buckets created without a driver")
        boolean isDefault) {}
