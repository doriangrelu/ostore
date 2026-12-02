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
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Demande de création d'un bucket.
 *
 * <p>La validation ne contrôle ici que la forme générale. Les règles complètes de nommage sont
 * appliquées par le serveur (erreur {@code INVALID_BUCKET_NAME}).
 *
 * @param name nom du bucket
 * @param driver instance de driver qui stockera ses objets ; {@code null} ou vide = driver par défaut
 * @param storage réglages de stockage (stratégie, emplacement) ; {@code null} = ceux du driver
 */
@Schema(description = "Bucket creation request")
public record CreateBucketRequest(
        @Schema(
                description = "Bucket name: 3-63 lowercase letters, digits, dots or hyphens",
                example = "invoices-2026",
                minLength = 3,
                maxLength = 63)
        @NotBlank
        @Size(min = 3, max = 63)
        String name,

        @Schema(description = "Storage driver instance (see GET /api/v1/drivers), default driver when absent or blank")
        @Nullable
        String driver,

        @Schema(description = "Storage settings (path layout, location), the driver's when absent") @Nullable
        BucketStorageRequest storage) {

    /** Bucket sur le driver par défaut. */
    public CreateBucketRequest(String name) {
        this(name, null, null);
    }

    /** Bucket sur ce driver, avec les réglages de stockage du driver. */
    public CreateBucketRequest(String name, @Nullable String driver) {
        this(name, driver, null);
    }
}
