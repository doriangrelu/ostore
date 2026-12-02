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
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Représentation d'un bucket.
 *
 * @param id identifiant de ressource
 * @param name nom du bucket (clé unique)
 * @param driver instance de driver qui stocke les objets du bucket
 * @param driverType type de ce driver (ex. {@code filesystem}, {@code s3}) ; {@code null} si le driver n'est plus
 *     configuré
 * @param storage réglages de stockage du bucket (stratégie, emplacement, révision)
 * @param createdAt date de création
 * @param objectCount nombre d'objets validés, sur le détail d'un bucket seulement ({@code null} dans une liste)
 * @param totalSize volume en octets des objets validés, sur le détail d'un bucket seulement ({@code null} dans une
 *     liste)
 */
@Schema(description = "Bucket")
public record BucketResponse(
        @Schema(description = "Resource identifier") UUID id,

        @Schema(description = "Bucket name (unique key)", example = "invoices-2026")
        String name,

        @Schema(description = "Storage driver instance of the bucket objects", example = "local")
        String driver,

        @Schema(description = "Type of that driver, absent when it is no longer configured", example = "filesystem")
        @Nullable
        String driverType,

        @Schema(description = "Storage settings of the bucket")
        BucketStorageResponse storage,

        @Schema(description = "Creation date") Instant createdAt,

        @Schema(description = "Number of committed objects, on the bucket detail only") @Nullable
        Long objectCount,

        @Schema(description = "Total size in bytes of the committed objects, on the bucket detail only") @Nullable
        Long totalSize) {}
