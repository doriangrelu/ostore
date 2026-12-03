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
import org.jspecify.annotations.Nullable;

/**
 * Nouveaux réglages de stockage d'un bucket, en remplacement complet des précédents (ADR-0019 §3).
 *
 * @param layout stratégie de chemins ; {@code null} = celle du driver
 * @param location emplacement relatif dans l'instance ; {@code null} ou vide = à sa racine
 * @param migration sort des blobs existants ; {@code null} = {@link StorageMigration#NEW_BLOBS_ONLY}
 */
@Schema(description = "New storage settings of a bucket, replacing the previous ones")
public record UpdateBucketStorageRequest(
        @Schema(description = "Path layout, the driver's when absent", example = "hashed") @Nullable
        String layout,

        @Schema(description = "Relative location in the driver instance, the root when absent", maxLength = 255)
        @Nullable
        String location,

        @Schema(
                description =
                        "What happens to existing blobs (NEW_BLOBS_ONLY, FULL or ON_ACCESS), NEW_BLOBS_ONLY when absent")
        @Nullable
        StorageMigration migration) {}
