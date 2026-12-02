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
import io.github.doriangrelu.ostore.contract.dto.LayoutListResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Stratégies de chemins des blobs disponibles (ADR-0019 §1). */
@Tag(name = "Layouts", description = "Blob path layouts")
@RequestMapping(path = ApiPaths.LAYOUTS, produces = APPLICATION_JSON_VALUE)
public interface LayoutApi {

    /** Liste les stratégies de chemins disponibles. */
    @Operation(summary = "List the available blob path layouts")
    @ApiResponse(responseCode = "200", description = "Layouts, sorted by name")
    @GetMapping
    LayoutListResponse layouts();
}
