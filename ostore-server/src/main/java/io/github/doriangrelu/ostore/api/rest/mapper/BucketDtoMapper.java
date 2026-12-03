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

import io.github.doriangrelu.ostore.application.port.in.DriverUseCases;
import io.github.doriangrelu.ostore.application.result.BucketDetails;
import io.github.doriangrelu.ostore.application.result.BucketStorageStatus;
import io.github.doriangrelu.ostore.contract.dto.BucketListResponse;
import io.github.doriangrelu.ostore.contract.dto.BucketResponse;
import io.github.doriangrelu.ostore.contract.dto.BucketStorageResponse;
import io.github.doriangrelu.ostore.contract.dto.BucketStorageStatusResponse;
import io.github.doriangrelu.ostore.contract.dto.StorageMigration;
import io.github.doriangrelu.ostore.contract.dto.StorageMigrationStatusResponse;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Conversion des buckets du domaine en DTO du contrat. Le type et la stratégie du driver viennent de sa
 * configuration : absents si l'instance n'est plus configurée.
 */
public final class BucketDtoMapper {

    private BucketDtoMapper() {}

    /** Bucket sans usage (création, liste) : nombre et volume ne sont calculés que sur le détail. */
    public static BucketResponse toResponse(Bucket bucket, DriverUseCases drivers) {
        return toResponse(bucket, drivers, null, null);
    }

    public static BucketResponse toResponse(BucketDetails details, DriverUseCases drivers) {
        var usage = details.usage();
        return toResponse(details.bucket(), drivers, usage.objectCount(), usage.totalSize());
    }

    public static BucketListResponse toListResponse(List<Bucket> buckets, DriverUseCases drivers) {
        return new BucketListResponse(
                buckets.stream().map(bucket -> toResponse(bucket, drivers)).toList());
    }

    private static BucketResponse toResponse(
            Bucket bucket, DriverUseCases drivers, @Nullable Long objectCount, @Nullable Long totalSize) {
        return new BucketResponse(
                bucket.id(),
                bucket.name().value(),
                bucket.driverId(),
                drivers.typeOf(bucket.driverId()).orElse(null),
                toStorageResponse(bucket, drivers),
                bucket.createdAt(),
                objectCount,
                totalSize);
    }

    /**
     * Réglages effectifs : la stratégie du bucket, sinon celle de son driver (aussi quand la stratégie du bucket
     * n'est plus disponible : c'est alors celle du driver qui range ses nouveaux blobs).
     */
    private static BucketStorageResponse toStorageResponse(Bucket bucket, DriverUseCases drivers) {
        var storage = bucket.storage();
        var fromDriver = storage.layout() == null || !drivers.isLayoutAvailable(storage.layout());
        var layout = fromDriver ? drivers.layoutOf(bucket.driverId()).orElse("") : storage.layout();
        return new BucketStorageResponse(layout, fromDriver, storage.location().value(), storage.revision());
    }

    /** Réglages de stockage d'un bucket et progression de sa dernière migration. */
    public static BucketStorageStatusResponse toStatusResponse(BucketStorageStatus status, DriverUseCases drivers) {
        var migration = status.migration();
        return new BucketStorageStatusResponse(
                toStorageResponse(status.bucket(), drivers),
                migration == null
                        ? null
                        : new StorageMigrationStatusResponse(
                                StorageMigration.valueOf(migration.mode().name()),
                                migration.revision(),
                                migration.pending(),
                                migration.moved(),
                                migration.failed(),
                                migration.startedAt(),
                                migration.finishedAt()));
    }
}
