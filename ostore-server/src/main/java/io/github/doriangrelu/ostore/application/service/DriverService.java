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
package io.github.doriangrelu.ostore.application.service;

import io.github.doriangrelu.ostore.application.port.in.DriverUseCases;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.result.DriverDescription;
import java.util.List;
import java.util.Optional;

/** Instances de drivers configurées, et celle attribuée par défaut aux nouveaux buckets. */
public final class DriverService implements DriverUseCases {

    private final StorageDrivers drivers;
    private final String defaultDriverId;

    /**
     * @param drivers instances de drivers configurées
     * @param defaultDriverId instance attribuée aux buckets créés sans driver
     */
    public DriverService(StorageDrivers drivers, String defaultDriverId) {
        this.drivers = drivers;
        this.defaultDriverId = defaultDriverId;
    }

    @Override
    public List<DriverDescription> list() {
        return drivers.instances().stream()
                .map(instance -> new DriverDescription(
                        instance.id(), instance.type(), instance.id().equals(defaultDriverId)))
                .toList();
    }

    @Override
    public Optional<String> typeOf(String driverId) {
        return drivers.typeOf(driverId);
    }
}
