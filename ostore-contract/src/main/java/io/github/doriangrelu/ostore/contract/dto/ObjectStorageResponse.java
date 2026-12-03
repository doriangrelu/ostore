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
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Emplacement du blob d'un objet, pour le diagnostic (ADR-0019 §1) : jamais de secret.
 *
 * @param objectId identifiant de l'objet
 * @param driver instance de driver qui range le blob
 * @param driverType type de cette instance ({@code filesystem}, {@code s3}…)
 * @param path chemin du blob enregistré en base, relatif à l'instance
 * @param address adresse du blob sur le support (chemin absolu, URI {@code s3://}…) ; {@code null} si le driver ne
 *     sait pas la donner
 * @param revision révision des réglages de stockage du bucket sous laquelle le blob a été écrit
 * @param bucketRevision révision actuelle des réglages du bucket : plus récente, le blob suit d'anciens réglages
 */
@Schema(description = "Where the blob of an object is stored, for diagnosis (never a secret)")
public record ObjectStorageResponse(
        @Schema(description = "Object identifier") UUID objectId,

        @Schema(description = "Driver instance that stores the blob", example = "local")
        String driver,

        @Schema(description = "Type of that driver instance", example = "filesystem")
        String driverType,

        @Schema(description = "Blob path recorded in the database, relative to the driver instance")
        String path,

        @Schema(
                description = "Blob address on the storage (absolute file path, s3:// URI...), absent when "
                        + "the driver cannot tell",
                example = "/var/lib/ostore/blobs/2026/12/03/0a1b2c")
        @Nullable
        String address,

        @Schema(description = "Storage revision of the bucket under which the blob was written")
        long revision,

        @Schema(description = "Current storage revision of the bucket; newer means the blob follows older settings")
        long bucketRevision) {}
