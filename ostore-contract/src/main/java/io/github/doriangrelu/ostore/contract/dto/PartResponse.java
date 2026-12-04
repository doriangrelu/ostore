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
 * Partie reçue d'un envoi.
 *
 * @param partNumber numéro de la partie
 * @param size taille en octets
 * @param etag empreinte MD5 hexadécimale de la partie, à renvoyer à la finalisation
 */
@Schema(description = "Part received by an upload")
public record PartResponse(
        @Schema(description = "Part number (1-10000)") int partNumber,
        @Schema(description = "Size in bytes") long size,

        @Schema(description = "Hexadecimal MD5 of the part, to send back on completion")
        String etag) {}
