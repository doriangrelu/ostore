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
 * Réglages de stockage d'un bucket (ADR-0019 §2).
 *
 * @param layout stratégie de chemins des nouveaux blobs
 * @param layoutFromDriver vrai si c'est celle de l'instance de driver (aucune n'est fixée sur le bucket)
 * @param location emplacement relatif des nouveaux blobs dans l'instance ; vide = à sa racine
 * @param revision révision des réglages, incrémentée à chaque changement
 */
@Schema(description = "Storage settings of a bucket")
public record BucketStorageResponse(
        @Schema(description = "Path layout of new blobs", example = "date")
        String layout,

        @Schema(description = "True when the bucket follows the layout of its driver instance")
        boolean layoutFromDriver,

        @Schema(description = "Relative location of new blobs in the driver instance, empty for its root")
        String location,

        @Schema(description = "Revision of the settings, increased on each change")
        long revision) {}
