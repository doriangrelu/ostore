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
 * Réglages de stockage d'un bucket et état de leur dernière migration.
 *
 * @param storage réglages actuels
 * @param migration dernier changement et sa progression ; absent si les réglages n'ont jamais changé
 */
@Schema(description = "Storage settings of a bucket and state of their last migration")
public record BucketStorageStatusResponse(
        @Schema(description = "Current storage settings") BucketStorageResponse storage,

        @Schema(description = "Last change and its progress, absent if the settings never changed") @Nullable
        StorageMigrationStatusResponse migration) {}
