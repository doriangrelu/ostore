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

import io.github.doriangrelu.ostore.application.port.in.BlobMigrationUseCases;
import io.github.doriangrelu.ostore.application.port.out.BlobMigrations;
import io.github.doriangrelu.ostore.application.port.out.BlobPurgeQueue;
import io.github.doriangrelu.ostore.application.port.out.BucketRepository;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.port.out.UnitOfWork;
import io.github.doriangrelu.ostore.application.result.MigrationOutcome;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import java.time.Clock;
import java.util.UUID;

/**
 * Déplacement d'un blob vers les réglages de stockage actuels de son bucket (ADR-0019 §3).
 *
 * <p>Le blob est copié (copie native du driver si possible) vers un blob neuf rangé selon les réglages actuels, puis
 * l'objet est mis à jour <b>sous condition</b> que son blob n'ait pas changé : un remplacement concurrent l'emporte
 * et le blob neuf est purgé. L'ancien blob est planifié pour purge, après le délai de grâce : une lecture en cours
 * sur l'ancien chemin se termine. Un objet engagé dans une transaction ouverte n'est pas déplacé.
 */
public final class BlobMigrationService implements BlobMigrationUseCases {

    private final ObjectRepository objects;
    private final BucketRepository buckets;
    private final BlobMigrations migrations;
    private final BlobPurgeQueue purgeQueue;
    private final UnitOfWork unitOfWork;
    private final BlobWriter writer;
    private final Clock clock;

    public BlobMigrationService(
            ObjectRepository objects,
            BucketRepository buckets,
            BlobMigrations migrations,
            BlobPurgeQueue purgeQueue,
            StorageDrivers drivers,
            UnitOfWork unitOfWork,
            Clock clock) {
        this.objects = objects;
        this.buckets = buckets;
        this.migrations = migrations;
        this.purgeQueue = purgeQueue;
        this.unitOfWork = unitOfWork;
        this.writer = new BlobWriter(drivers, purgeQueue, unitOfWork);
        this.clock = clock;
    }

    @Override
    public MigrationOutcome migrate(UUID objectId) {
        var object = objects.find(objectId).filter(found -> found.replaces() == null);
        var bucket = object.flatMap(found -> buckets.findById(found.bucketId()));
        if (object.isEmpty() || bucket.isEmpty() || isCurrent(object.get(), bucket.get())) {
            return MigrationOutcome.OBSOLETE;
        }
        if (object.get().isPending() || objects.findPendingReplacement(objectId).isPresent()) {
            return MigrationOutcome.POSTPONED;
        }
        return move(object.get(), bucket.get());
    }

    private static boolean isCurrent(StoredObject object, Bucket bucket) {
        return object.storageRevision() >= bucket.storage().revision();
    }

    private MigrationOutcome move(StoredObject object, Bucket bucket) {
        var moved = writer.copy(object, bucket, clock.instant());
        boolean updated;
        try {
            updated = unitOfWork.execute(() -> recordMove(object, moved));
        } catch (RuntimeException e) {
            writer.purgeAfterFailure(moved.blob(), e);
            throw e;
        }
        if (!updated) {
            // Contenu remplacé ou objet supprimé pendant la copie : la copie est sans objet, purgée aussitôt.
            purgeQueue.release(moved.blob());
            return MigrationOutcome.OBSOLETE;
        }
        return MigrationOutcome.MOVED;
    }

    /** Dans une unité de travail : nouvel emplacement de l'objet, ancien blob à purger, déplacement compté. */
    private boolean recordMove(StoredObject object, StoredObject.Content moved) {
        if (!objects.moveBlob(object.id(), object.blob(), moved)) {
            return false;
        }
        if (!purgeQueue.cancel(moved.blob())) {
            throw new StorageException("Blob %s was claimed for purge before its move was recorded"
                    .formatted(moved.blob().path()));
        }
        purgeQueue.schedule(object.blob());
        migrations.recordMoved(object.bucketId(), moved.storageRevision());
        return true;
    }
}
