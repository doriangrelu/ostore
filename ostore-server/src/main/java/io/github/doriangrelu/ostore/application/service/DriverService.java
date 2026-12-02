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

import static java.util.stream.Collectors.counting;
import static java.util.stream.Collectors.groupingBy;

import io.github.doriangrelu.ostore.application.port.in.DriverUseCases;
import io.github.doriangrelu.ostore.application.port.out.BucketRepository;
import io.github.doriangrelu.ostore.application.port.out.DriverInstance;
import io.github.doriangrelu.ostore.application.port.out.PathLayout;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.result.DriverDescription;
import io.github.doriangrelu.ostore.domain.exception.DriverNotFoundException;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Instances de drivers configurées, celle attribuée par défaut et le nombre de buckets de chacune. */
public final class DriverService implements DriverUseCases {

    private final StorageDrivers drivers;
    private final BucketRepository buckets;
    private final String defaultDriverId;

    /**
     * @param drivers instances de drivers configurées
     * @param buckets buckets, comptés par driver
     * @param defaultDriverId instance attribuée aux buckets créés sans driver
     */
    public DriverService(StorageDrivers drivers, BucketRepository buckets, String defaultDriverId) {
        this.drivers = drivers;
        this.buckets = buckets;
        this.defaultDriverId = defaultDriverId;
    }

    @Override
    public List<DriverDescription> list() {
        var counts = bucketCounts();
        return drivers.instances().stream()
                .map(instance -> describe(instance, counts))
                .toList();
    }

    @Override
    public DriverDescription get(String driverId) {
        return drivers.instances().stream()
                .filter(instance -> instance.id().equals(driverId))
                .findFirst()
                .map(instance -> describe(instance, bucketCounts()))
                .orElseThrow(() -> new DriverNotFoundException(driverId));
    }

    @Override
    public Optional<String> typeOf(String driverId) {
        return drivers.typeOf(driverId);
    }

    @Override
    public Optional<String> layoutOf(String driverId) {
        return drivers.instances().stream()
                .filter(instance -> instance.id().equals(driverId))
                .map(DriverInstance::layout)
                .findFirst();
    }

    @Override
    public boolean isLayoutAvailable(String name) {
        return drivers.layoutNamed(name).isPresent();
    }

    @Override
    public List<PathLayout> layouts() {
        return drivers.layouts();
    }

    private DriverDescription describe(DriverInstance instance, Map<String, Long> counts) {
        return new DriverDescription(
                instance.id(),
                instance.type(),
                instance.id().equals(defaultDriverId),
                instance.description(),
                instance.layout(),
                instance.publicProperties(),
                counts.getOrDefault(instance.id(), 0L));
    }

    /** Buckets par driver : la liste des buckets est courte, un comptage en mémoire suffit. */
    private Map<String, Long> bucketCounts() {
        return buckets.findAll().stream().collect(groupingBy(Bucket::driverId, counting()));
    }
}
