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
package io.github.doriangrelu.ostore.api.rest.mapper;

import io.github.doriangrelu.ostore.application.port.out.PathLayout;
import io.github.doriangrelu.ostore.application.result.DriverDescription;
import io.github.doriangrelu.ostore.contract.dto.DriverListResponse;
import io.github.doriangrelu.ostore.contract.dto.DriverResponse;
import io.github.doriangrelu.ostore.contract.dto.LayoutListResponse;
import io.github.doriangrelu.ostore.contract.dto.LayoutResponse;
import java.util.List;

/** Conversion des drivers et des stratégies de chemins en DTO du contrat. */
public final class DriverDtoMapper {

    private DriverDtoMapper() {}

    public static DriverResponse toResponse(DriverDescription driver) {
        return new DriverResponse(
                driver.id(),
                driver.type(),
                driver.isDefault(),
                driver.description(),
                driver.defaultLayout(),
                driver.publicProperties(),
                driver.bucketCount());
    }

    public static DriverListResponse toListResponse(List<DriverDescription> drivers) {
        return new DriverListResponse(
                drivers.stream().map(DriverDtoMapper::toResponse).toList());
    }

    public static LayoutListResponse toLayoutListResponse(List<PathLayout> layouts) {
        return new LayoutListResponse(layouts.stream()
                .map(layout -> new LayoutResponse(layout.name(), layout.description()))
                .toList());
    }
}
