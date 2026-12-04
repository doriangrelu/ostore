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
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Finalisation d'un envoi : liste des parties à assembler, par numéro strictement croissant.
 *
 * @param parts parties à assembler, dans l'ordre ; les parties reçues absentes de la liste sont purgées
 */
@Schema(description = "Completion of an upload: parts to assemble, by strictly increasing number")
public record CompleteUploadRequest(
        @Schema(description = "Parts to assemble, in order; received parts not listed are discarded") @NotNull
        List<@Valid CompletedPart> parts) {}
