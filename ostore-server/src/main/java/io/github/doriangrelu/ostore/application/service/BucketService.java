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

import io.github.doriangrelu.ostore.application.port.in.BucketUseCases;
import io.github.doriangrelu.ostore.application.port.out.BlobMigrations;
import io.github.doriangrelu.ostore.application.port.out.BucketRepository;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.port.out.UnitOfWork;
import io.github.doriangrelu.ostore.application.result.BucketDetails;
import io.github.doriangrelu.ostore.application.result.BucketStorageStatus;
import io.github.doriangrelu.ostore.domain.exception.BucketAlreadyExistsException;
import io.github.doriangrelu.ostore.domain.exception.BucketNotEmptyException;
import io.github.doriangrelu.ostore.domain.exception.BucketNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.ConcurrentStorageUpdateException;
import io.github.doriangrelu.ostore.domain.exception.InvalidStorageSettingsException;
import io.github.doriangrelu.ostore.domain.exception.UnknownStorageDriverException;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import io.github.doriangrelu.ostore.domain.model.BucketStorage;
import io.github.doriangrelu.ostore.domain.model.StorageMigrationMode;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.model.vo.StorageLocation;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Implémentation des cas d'usage des buckets.
 *
 * <p>Classe à champs privés, et non {@code record} : un service ne doit exposer aucun accesseur vers ses
 * ports de sortie.
 *
 * <p>La vérification d'existence avant création donne une erreur claire dans le cas courant ; la
 * contrainte d'unicité en base reste l'arbitre en cas de création concurrente.
 */
public final class BucketService implements BucketUseCases {

    private final BucketRepository buckets;
    private final ObjectRepository objects;
    private final Clock clock;
    private final StorageDrivers drivers;
    private final BlobMigrations migrations;
    private final UnitOfWork unitOfWork;
    private final String defaultDriverId;

    /**
     * @param buckets stockage des métadonnées de buckets
     * @param objects stockage des métadonnées d'objets (contrôle « bucket vide »)
     * @param clock horloge (injectée pour rester testable)
     * @param drivers instances de drivers configurées (contrôle du driver demandé)
     * @param migrations file des blobs à déplacer et suivi des migrations (ADR-0019 §3)
     * @param unitOfWork transaction d'un changement de réglages et de sa mise en file
     * @param defaultDriverId instance de driver attribuée aux buckets créés sans driver
     */
    public BucketService(
            BucketRepository buckets,
            ObjectRepository objects,
            Clock clock,
            StorageDrivers drivers,
            BlobMigrations migrations,
            UnitOfWork unitOfWork,
            String defaultDriverId) {
        this.buckets = buckets;
        this.objects = objects;
        this.clock = clock;
        this.drivers = drivers;
        this.migrations = migrations;
        this.unitOfWork = unitOfWork;
        this.defaultDriverId = defaultDriverId;
    }

    @Override
    public Bucket create(
            BucketName name, @Nullable String driverId, @Nullable String layout, @Nullable String location) {
        var driver = driverId == null || driverId.isBlank() ? defaultDriverId : driverId;
        if (drivers.typeOf(driver).isEmpty()) {
            throw new UnknownStorageDriverException(driver);
        }
        var storage = new BucketStorage(checkedLayout(layout), StorageLocation.of(location), 0);
        if (buckets.findByName(name).isPresent()) {
            throw new BucketAlreadyExistsException(name);
        }
        return buckets.insert(Bucket.create(name, driver, storage, clock.instant()));
    }

    @Override
    public Bucket updateStorage(
            BucketName name, @Nullable String layout, @Nullable String location, StorageMigrationMode mode) {
        var bucket = get(name);
        var current = bucket.storage();
        // La stratégie actuelle reste acceptée telle quelle, même si elle n'est plus disponible : changer
        // l'emplacement seul ne doit pas exiger de la changer aussi.
        var requested = Objects.equals(layout, current.layout()) ? layout : checkedLayout(layout);
        var storage = current.change(requested, StorageLocation.of(location));
        var changed = !storage.equals(current);
        // Sans changement, seule une demande de déplacement (complet ou à l'accès) a un effet : elle (re)lance.
        if (!changed && mode == StorageMigrationMode.NEW_BLOBS_ONLY) {
            return bucket;
        }
        var updated = bucket.withStorage(storage);
        var now = clock.instant();
        return unitOfWork.execute(() -> {
            // Même sans changement (relance), la mise à jour conditionnelle verrouille la ligne du bucket : deux
            // demandes simultanées s'enchaînent au lieu de se croiser dans la file.
            if (!buckets.updateStorage(updated, current.revision())) {
                throw new ConcurrentStorageUpdateException(name);
            }
            migrations.record(bucket.id(), mode, storage.revision(), now);
            if (mode == StorageMigrationMode.FULL) {
                migrations.enqueueOutdated(bucket.id(), storage.revision(), now);
            } else {
                // Le mode du dernier changement l'emporte : une migration complète en cours s'arrête.
                migrations.clear(bucket.id());
            }
            return updated;
        });
    }

    @Override
    public BucketStorageStatus storageStatus(BucketName name) {
        var bucket = get(name);
        return new BucketStorageStatus(bucket, migrations.find(bucket.id()).orElse(null));
    }

    /** Stratégie demandée, si elle est disponible ; {@code null} ou vide = celle du driver. */
    private @Nullable String checkedLayout(@Nullable String layout) {
        if (layout == null || layout.isBlank()) {
            return null;
        }
        if (drivers.layoutNamed(layout).isEmpty()) {
            throw new InvalidStorageSettingsException("unknown path layout '%s'".formatted(layout));
        }
        return layout;
    }

    @Override
    public BucketDetails details(BucketName name) {
        var bucket = get(name);
        return new BucketDetails(bucket, objects.usageOf(bucket.id()));
    }

    @Override
    public Bucket get(BucketName name) {
        return buckets.findByName(name).orElseThrow(() -> new BucketNotFoundException(name));
    }

    @Override
    public List<Bucket> list() {
        return buckets.findAll();
    }

    /** @throws BucketNotEmptyException si le bucket contient encore des objets */
    @Override
    public void delete(BucketName name) {
        var bucket = get(name);
        if (objects.existsInBucket(bucket.id())) {
            throw new BucketNotEmptyException(name);
        }
        unitOfWork.execute(() -> {
            migrations.forget(bucket.id());
            buckets.delete(bucket);
            return null;
        });
    }
}
