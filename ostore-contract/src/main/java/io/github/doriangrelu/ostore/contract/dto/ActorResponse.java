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
 * Qui a agi sur une transaction : une trace, jamais un contrôle d'accès (les transactions sont partagées).
 *
 * @param sub sujet du jeton de l'appelant, l'identité qui fait foi
 * @param name nom lisible au moment de l'action ({@code preferred_username}, sinon le sujet)
 */
@Schema(description = "Caller who acted on a transaction (a trace, not an access control)")
public record ActorResponse(
        @Schema(description = "Subject of the caller's token")
        String sub,

        @Schema(description = "Readable name at the time of the action (preferred_username, else the subject)")
        String name) {}
