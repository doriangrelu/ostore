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

import io.github.doriangrelu.ostore.application.io.LazySequence;
import io.github.doriangrelu.ostore.application.io.MeteredInputStream;
import io.github.doriangrelu.ostore.application.port.out.BlobPurgeQueue;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.port.out.UnitOfWork;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.domain.model.vo.PartList;
import io.github.doriangrelu.ostore.domain.util.Identifiers;
import io.github.doriangrelu.ostore.driver.spi.StorageDriver;
import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import io.github.doriangrelu.ostore.driver.spi.model.BlobPath;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Écriture de blobs neufs, partagée par les objets, les envois en plusieurs parties et la migration des blobs
 * (ADR-0019 §3).
 *
 * <p>Ordre des écritures (ADR-0006) : une intention de purge du blob neuf est enregistrée et validée, puis le
 * contenu est écrit, puis les métadonnées sont enregistrées dans une {@link UnitOfWork} qui annule l'intention. Si
 * une étape échoue, la purge de l'orphelin est avancée. Chaque contenu retient la révision de stockage du bucket
 * sous laquelle il a été écrit.
 */
final class BlobWriter {

    private final StorageDrivers drivers;
    private final BlobPurgeQueue purgeQueue;
    private final UnitOfWork unitOfWork;

    BlobWriter(StorageDrivers drivers, BlobPurgeQueue purgeQueue, UnitOfWork unitOfWork) {
        this.drivers = drivers;
        this.purgeQueue = purgeQueue;
        this.unitOfWork = unitOfWork;
    }

    /**
     * Écrit un contenu dans un blob neuf, rangé selon la stratégie de chemins du driver, et vérifie sa taille.
     * En cas d'échec, le blob éventuellement écrit est planifié pour purge.
     */
    StoredObject.Content write(Bucket bucket, InputStream content, long expectedSize, String contentType, Instant now) {
        var driverId = bucket.driverId();
        var location = newLocation(bucket, now);
        purgeQueue.reserve(location);
        var metered = new MeteredInputStream(content);
        try {
            drivers.driver(driverId).write(new BlobPath(location.path()), metered, expectedSize);
            metered.requireExactly(expectedSize);
        } catch (RuntimeException e) {
            purgeAfterFailure(location, e);
            throw e;
        }
        return new StoredObject.Content(
                location,
                metered.count(),
                metered.md5Hex(),
                contentType,
                bucket.storage().revision());
    }

    /**
     * Copie le contenu d'une source vers un blob neuf du bucket cible. Sur la même instance, le driver
     * copie lui-même s'il le sait (ADR-0018 §3) : le contenu ne transite pas par le serveur, et sa taille et son ETag
     * sont repris de la source. Sinon, ou entre deux instances, la copie se fait en flux : son MD5 doit être l'ETag de
     * la source, sauf pour un objet assemblé (ETag multipart), dont seule la taille est vérifiée et l'ETag repris.
     */
    StoredObject.Content copy(StoredObject source, Bucket target, Instant now) {
        var driverId = target.driverId();
        if (driverId.equals(source.blob().driverId())) {
            var location = newLocation(target, now);
            purgeQueue.reserve(location);
            boolean copied;
            try {
                copied = drivers.driver(driverId)
                        .copy(new BlobPath(source.blob().path()), new BlobPath(location.path()));
            } catch (RuntimeException e) {
                purgeAfterFailure(location, e);
                throw e;
            }
            if (copied) {
                return new StoredObject.Content(
                        location,
                        source.size(),
                        source.etag(),
                        source.contentType(),
                        target.storage().revision());
            }
            // Rien n'a été écrit : l'intention de purge est sans objet (si le job l'a prise, il ne trouvera rien).
            purgeQueue.cancel(location);
        }
        try (var sourceContent = drivers.driver(source.blob().driverId())
                .read(new BlobPath(source.blob().path()), Optional.empty())) {
            var copy = write(target, sourceContent, source.size(), source.contentType(), now);
            if (PartList.isAssembledEtag(source.etag())) {
                // ETag multipart : non recalculable sur le contenu ; la taille exacte est vérifiée par l'écriture.
                return new StoredObject.Content(
                        copy.blob(), copy.size(), source.etag(), copy.contentType(), copy.storageRevision());
            }
            if (!copy.etag().equals(source.etag())) {
                // Contenu lu différent de celui enregistré (support altéré) : la copie n'est pas utilisée.
                var mismatch = new StorageException("Copy of blob %s does not match its ETag (%s, expected %s)"
                        .formatted(source.blob().path(), copy.etag(), source.etag()));
                purgeAfterFailure(copy.blob(), mismatch);
                throw mismatch;
            }
            return copy;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Assemble des blobs, dans l'ordre, en un blob neuf du bucket (ADR-0010). Le driver assemble lui-même s'il le sait
     * et si toutes les parties sont sur lui : le contenu ne transite pas par le serveur. Sinon les parties sont relues
     * en flux, l'une après l'autre, et écrites à la suite. Taille et ETag sont donnés par l'appelant, jamais recalculés
     * sur le contenu assemblé.
     */
    StoredObject.Content compose(
            Bucket bucket, List<BlobLocation> parts, long size, String etag, String contentType, Instant now) {
        var location = newLocation(bucket, now);
        purgeQueue.reserve(location);
        var driver = drivers.driver(location.driverId());
        var target = new BlobPath(location.path());
        try {
            boolean sameDriver = parts.stream().allMatch(part -> part.driverId().equals(location.driverId()));
            var paths = parts.stream().map(part -> new BlobPath(part.path())).toList();
            if (!sameDriver || !driver.compose(paths, target)) {
                // Rien n'a été écrit par compose : la cible est écrite en flux, sous la même intention de purge.
                writeChained(driver, target, parts, size);
            }
        } catch (RuntimeException e) {
            purgeAfterFailure(location, e);
            throw e;
        }
        return new StoredObject.Content(
                location, size, etag, contentType, bucket.storage().revision());
    }

    /** Écrit les parties à la suite : chacune est ouverte quand la précédente est lue, et fermée après. */
    private void writeChained(StorageDriver driver, BlobPath target, List<BlobLocation> parts, long size) {
        var streams = parts.stream()
                .map(part -> drivers.driver(part.driverId()).read(new BlobPath(part.path()), Optional.empty()))
                .iterator();
        // MeteredInputStream ne ferme pas son flux : la séquence est fermée ici, avec la partie en cours de lecture.
        try (var chained = LazySequence.of(streams)) {
            var metered = new MeteredInputStream(chained);
            driver.write(target, metered, size);
            metered.requireExactly(size);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Avance la purge d'un blob orphelin après un échec. Si cela échoue aussi (base indisponible), son erreur est
     * jointe à l'erreur d'origine, qui reste celle remontée, et l'intention de purge garde son échéance.
     */
    void purgeAfterFailure(BlobLocation location, RuntimeException failure) {
        try {
            purgeQueue.release(location);
        } catch (RuntimeException purgeFailure) {
            failure.addSuppressed(purgeFailure);
        }
    }

    /**
     * Emplacement d'un blob neuf, selon les réglages de stockage du bucket (ADR-0019 §2) : sa stratégie de chemins,
     * sinon celle de l'instance (aussi si sa stratégie n'est plus disponible), sous son emplacement relatif.
     */
    BlobLocation newLocation(Bucket bucket, Instant now) {
        var driverId = bucket.driverId();
        var storage = bucket.storage();
        var layout = drivers.layoutFor(driverId, storage.layout());
        var path = layout.pathOf(Identifiers.newId(now), now).value();
        return new BlobLocation(driverId, storage.location().resolve(path));
    }

    /** Enregistre les métadonnées dans une unité de travail ; en cas d'échec, le blob écrit est purgé. */
    <T> T persistOrPurge(StoredObject.Content written, Supplier<T> persistence) {
        try {
            return unitOfWork.execute(() -> {
                var stored = persistence.get();
                // Dans la même transaction que l'objet : l'intention de purge ne disparaît que s'il est enregistré.
                // Si le job l'a déjà prise en charge (dépôt plus long que le délai des orphelins), le blob est
                // peut-être supprimé : l'objet n'est pas enregistré, le client recommence.
                if (!purgeQueue.cancel(written.blob())) {
                    throw new StorageException("Blob %s was claimed for purge before its object was stored: upload "
                                    .formatted(written.blob().path())
                            + "longer than ostore.purge.orphan-delay");
                }
                return stored;
            });
        } catch (RuntimeException e) {
            purgeAfterFailure(written.blob(), e);
            throw e;
        }
    }
}
