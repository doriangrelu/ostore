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
package io.github.doriangrelu.ostore.contract.api;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.contract.dto.IdentityResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Identité de l'appelant (ADR-0008 §3) : authentification seule, sans droit requis. */
@Tag(name = "Identity", description = "Caller identity and rights")
@RequestMapping(path = ApiPaths.ME, produces = APPLICATION_JSON_VALUE)
public interface IdentityApi {

    /** Nom et droits reconnus de l'appelant. */
    @Operation(summary = "Get the caller's name and rights")
    @ApiResponse(responseCode = "200", description = "Caller identity")
    @GetMapping
    IdentityResponse me();
}
