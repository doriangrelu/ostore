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
import java.util.Set;

/**
 * Identité et droits de l'appelant (ADR-0008 §3), pour diagnostiquer un jeton et adapter la console.
 *
 * @param name nom de l'appelant ({@code preferred_username} du jeton, sinon son sujet) ; {@code anonymous} quand la
 *     sécurité est coupée
 * @param securityEnabled {@code false} : sécurité coupée, tout appel a tous les droits
 * @param rights droits reconnus, implications comprises
 */
@Schema(description = "Caller identity and rights")
public record IdentityResponse(
        @Schema(description = "Caller name (preferred_username, else subject); anonymous when security is disabled")
        String name,

        @Schema(description = "False when security is disabled: every call has every right")
        boolean securityEnabled,

        @Schema(description = "Rights granted to the caller, implied rights included")
        Set<AccessRight> rights) {}
