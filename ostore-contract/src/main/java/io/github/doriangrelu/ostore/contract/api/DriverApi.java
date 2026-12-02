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
import io.github.doriangrelu.ostore.contract.dto.DriverListResponse;
import io.github.doriangrelu.ostore.contract.dto.DriverResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

/** Instances de drivers de stockage configurées, pour choisir celle d'un nouveau bucket. */
@Tag(name = "Drivers", description = "Configured storage driver instances")
@RequestMapping(path = ApiPaths.DRIVERS, produces = APPLICATION_JSON_VALUE)
public interface DriverApi {

    /** Liste les instances de drivers configurées. */
    @Operation(summary = "List the configured storage driver instances")
    @ApiResponse(responseCode = "200", description = "Driver instances, sorted by identifier")
    @GetMapping
    DriverListResponse list();

    /** Détail d'une instance de driver. */
    @Operation(summary = "Get a storage driver instance, with the number of buckets it stores")
    @ApiResponse(responseCode = "200", description = "Driver instance")
    @ApiResponse(responseCode = "404", description = "STORAGE_DRIVER_NOT_FOUND")
    @GetMapping("/{id}")
    DriverResponse get(@Parameter(description = "Driver instance identifier") @PathVariable("id") String id);
}
