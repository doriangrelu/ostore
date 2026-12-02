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
package io.github.doriangrelu.ostore.api.rest.controller;

import static io.github.doriangrelu.ostore.api.rest.mapper.DriverDtoMapper.toLayoutListResponse;

import io.github.doriangrelu.ostore.application.port.in.DriverUseCases;
import io.github.doriangrelu.ostore.contract.api.LayoutApi;
import io.github.doriangrelu.ostore.contract.dto.LayoutListResponse;
import org.springframework.web.bind.annotation.RestController;

/** Stratégies de chemins des blobs disponibles (ADR-0019 §1). */
@RestController
public class LayoutController implements LayoutApi {

    private final DriverUseCases drivers;

    public LayoutController(DriverUseCases drivers) {
        this.drivers = drivers;
    }

    @Override
    public LayoutListResponse layouts() {
        return toLayoutListResponse(drivers.layouts());
    }
}
