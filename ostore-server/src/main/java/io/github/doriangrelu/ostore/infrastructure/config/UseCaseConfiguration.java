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
package io.github.doriangrelu.ostore.infrastructure.config;

import io.github.doriangrelu.ostore.application.port.in.BlobMigrationUseCases;
import io.github.doriangrelu.ostore.application.port.in.BucketUseCases;
import io.github.doriangrelu.ostore.application.port.in.DriverUseCases;
import io.github.doriangrelu.ostore.application.port.in.ObjectUseCases;
import io.github.doriangrelu.ostore.application.port.in.TransactionUseCases;
import io.github.doriangrelu.ostore.application.port.in.UploadUseCases;
import io.github.doriangrelu.ostore.application.port.out.BlobMigrations;
import io.github.doriangrelu.ostore.application.port.out.BlobPurgeQueue;
import io.github.doriangrelu.ostore.application.port.out.BucketRepository;
import io.github.doriangrelu.ostore.application.port.out.CurrentActor;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.OpenUploads;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.port.out.TransactionRepository;
import io.github.doriangrelu.ostore.application.port.out.UnitOfWork;
import io.github.doriangrelu.ostore.application.port.out.UploadRepository;
import io.github.doriangrelu.ostore.application.service.BlobMigrationService;
import io.github.doriangrelu.ostore.application.service.BucketService;
import io.github.doriangrelu.ostore.application.service.DriverService;
import io.github.doriangrelu.ostore.application.service.ObjectService;
import io.github.doriangrelu.ostore.application.service.TransactionService;
import io.github.doriangrelu.ostore.application.service.UploadService;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectSizeLimit;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionPolicy;
import io.github.doriangrelu.ostore.domain.model.vo.UploadPolicy;
import io.github.doriangrelu.ostore.infrastructure.properties.LimitProperties;
import io.github.doriangrelu.ostore.infrastructure.properties.StorageProperties;
import io.github.doriangrelu.ostore.infrastructure.properties.TransactionProperties;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Câblage explicite des cas d'usage : le domaine et l'application restent sans annotation Spring
 * (ADR-0002).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({TransactionProperties.class, LimitProperties.class})
class UseCaseConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    TransactionPolicy transactionPolicy(TransactionProperties properties) {
        return new TransactionPolicy(properties.defaultTtl(), properties.maxTtl());
    }

    @Bean
    ObjectSizeLimit objectSizeLimit(LimitProperties properties) {
        return new ObjectSizeLimit(properties.maxObjectSize().toBytes());
    }

    @Bean
    BucketUseCases bucketUseCases(
            BucketRepository buckets,
            ObjectRepository objects,
            Clock clock,
            StorageDrivers drivers,
            BlobMigrations migrations,
            UnitOfWork unitOfWork,
            StorageProperties storage) {
        return new BucketService(buckets, objects, clock, drivers, migrations, unitOfWork, storage.defaultDriver());
    }

    @Bean
    BlobMigrationUseCases blobMigrationUseCases(
            ObjectRepository objects,
            BucketRepository buckets,
            BlobMigrations migrations,
            BlobPurgeQueue purgeQueue,
            StorageDrivers drivers,
            UnitOfWork unitOfWork,
            Clock clock) {
        return new BlobMigrationService(objects, buckets, migrations, purgeQueue, drivers, unitOfWork, clock);
    }

    @Bean
    DriverUseCases driverUseCases(StorageDrivers drivers, BucketRepository buckets, StorageProperties storage) {
        return new DriverService(drivers, buckets, storage.defaultDriver());
    }

    @Bean
    ObjectUseCases objectUseCases(
            BucketRepository buckets,
            ObjectRepository objects,
            OpenUploads openUploads,
            TransactionRepository transactions,
            BlobPurgeQueue purgeQueue,
            StorageDrivers drivers,
            UnitOfWork unitOfWork,
            TransactionPolicy policy,
            ObjectSizeLimit sizeLimit,
            Clock clock,
            BlobMigrations migrations,
            CurrentActor actor) {
        return new ObjectService(
                buckets,
                objects,
                openUploads,
                transactions,
                purgeQueue,
                drivers,
                unitOfWork,
                policy,
                sizeLimit,
                clock,
                migrations,
                actor);
    }

    @Bean
    TransactionUseCases transactionUseCases(
            TransactionRepository transactions,
            ObjectRepository objects,
            OpenUploads openUploads,
            UnitOfWork unitOfWork,
            TransactionPolicy policy,
            Clock clock,
            CurrentActor actor) {
        return new TransactionService(transactions, objects, openUploads, unitOfWork, policy, clock, actor);
    }

    @Bean
    UploadUseCases uploadUseCases(
            UploadRepository uploads,
            ObjectUseCases objects,
            TransactionUseCases transactions,
            BucketRepository buckets,
            ObjectRepository objectRepository,
            TransactionRepository transactionRepository,
            BlobPurgeQueue purgeQueue,
            StorageDrivers drivers,
            UnitOfWork unitOfWork,
            UploadPolicy policy,
            ObjectSizeLimit sizeLimit,
            Clock clock) {
        return new UploadService(
                uploads,
                objects,
                transactions,
                buckets,
                objectRepository,
                transactionRepository,
                purgeQueue,
                drivers,
                unitOfWork,
                policy,
                sizeLimit,
                clock);
    }
}
