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
 * Réglages de stockage demandés pour un nouveau bucket (ADR-0019 §2).
 *
 * @param layout stratégie de chemins (voir {@code GET /api/v1/layouts}) ; {@code null} = celle du driver
 * @param location emplacement relatif dans l'instance de driver ; {@code null} ou vide = à sa racine
 */
@Schema(description = "Storage settings of a new bucket")
public record BucketStorageRequest(
        @Schema(description = "Path layout (see GET /api/v1/layouts), the driver's when absent", example = "hashed")
        @Nullable
        String layout,

        @Schema(
                description = "Relative location in the driver instance: lowercase segments [a-z0-9._-] separated"
                        + " by '/', no '.' or '..'; the root when absent",
                example = "tenants/acme",
                maxLength = 255)
        @Nullable
        String location) {}
