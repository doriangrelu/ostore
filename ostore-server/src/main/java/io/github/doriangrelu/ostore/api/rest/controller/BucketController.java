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

import static io.github.doriangrelu.ostore.api.rest.mapper.BucketDtoMapper.toListResponse;
import static io.github.doriangrelu.ostore.api.rest.mapper.BucketDtoMapper.toResponse;
import static io.github.doriangrelu.ostore.api.rest.mapper.BucketDtoMapper.toStatusResponse;

import io.github.doriangrelu.ostore.application.port.in.BucketUseCases;
import io.github.doriangrelu.ostore.application.port.in.DriverUseCases;
import io.github.doriangrelu.ostore.contract.api.BucketApi;
import io.github.doriangrelu.ostore.contract.dto.BucketListResponse;
import io.github.doriangrelu.ostore.contract.dto.BucketResponse;
import io.github.doriangrelu.ostore.contract.dto.BucketStorageStatusResponse;
import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.UpdateBucketStorageRequest;
import io.github.doriangrelu.ostore.domain.model.StorageMigrationMode;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import org.springframework.web.bind.annotation.RestController;

/** Adaptateur REST des buckets : mapping HTTP, validation et documentation viennent du contrat. */
@RestController
public class BucketController implements BucketApi {

    private final BucketUseCases buckets;
    private final DriverUseCases drivers;

    public BucketController(BucketUseCases buckets, DriverUseCases drivers) {
        this.buckets = buckets;
        this.drivers = drivers;
    }

    @Override
    public BucketResponse create(CreateBucketRequest request) {
        var storage = request.storage();
        var bucket = buckets.create(
                new BucketName(request.name()),
                request.driver(),
                storage == null ? null : storage.layout(),
                storage == null ? null : storage.location());
        return toResponse(bucket, drivers);
    }

    @Override
    public BucketListResponse list() {
        return toListResponse(buckets.list(), drivers);
    }

    @Override
    public BucketResponse get(String name) {
        return toResponse(buckets.details(new BucketName(name)), drivers);
    }

    @Override
    public BucketStorageStatusResponse storageStatus(String name) {
        return toStatusResponse(buckets.storageStatus(new BucketName(name)), drivers);
    }

    /** Sans mode, seuls les nouveaux blobs suivent les nouveaux réglages (ADR-0019 §3). */
    @Override
    public BucketResponse updateStorage(String name, UpdateBucketStorageRequest request) {
        var mode = request.migration() == null
                ? StorageMigrationMode.NEW_BLOBS_ONLY
                : StorageMigrationMode.valueOf(request.migration().name());
        var bucket = buckets.updateStorage(new BucketName(name), request.layout(), request.location(), mode);
        return toResponse(bucket, drivers);
    }

    @Override
    public void delete(String name) {
        buckets.delete(new BucketName(name));
    }
}
