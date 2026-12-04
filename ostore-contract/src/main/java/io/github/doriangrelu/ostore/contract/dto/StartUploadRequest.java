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
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Démarrage d'un envoi en plusieurs parties d'un nouvel objet : ce que le dépôt simple reçoit en paramètre et en
 * en-têtes.
 *
 * @param name nom libre de l'objet, optionnel
 * @param contentType type MIME, {@code application/octet-stream} s'il est absent
 * @param metadata métadonnées utilisateur, nom en minuscules
 */
@Schema(description = "Start of an upload in parts of a new object")
public record StartUploadRequest(
        @Schema(description = "Free, optional name (e.g. file name)", example = "video.mp4") @Nullable
        String name,

        @Schema(description = "MIME type, application/octet-stream when absent", example = "video/mp4") @Nullable
        String contentType,

        @Schema(description = "User metadata") @Nullable Map<String, String> metadata) {}
