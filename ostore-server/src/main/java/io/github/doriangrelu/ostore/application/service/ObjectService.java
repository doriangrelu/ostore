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

import io.github.doriangrelu.ostore.application.command.CopyObjectCommand;
import io.github.doriangrelu.ostore.application.command.CreateObjectCommand;
import io.github.doriangrelu.ostore.application.command.ReplaceObjectCommand;
import io.github.doriangrelu.ostore.application.command.TransactionMode;
import io.github.doriangrelu.ostore.application.io.MeteredInputStream;
import io.github.doriangrelu.ostore.application.port.in.ObjectUseCases;
import io.github.doriangrelu.ostore.application.port.out.BlobPurgeQueue;
import io.github.doriangrelu.ostore.application.port.out.BucketRepository;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.port.out.TransactionRepository;
import io.github.doriangrelu.ostore.application.port.out.UnitOfWork;
import io.github.doriangrelu.ostore.application.result.ObjectContent;
import io.github.doriangrelu.ostore.application.result.ObjectPage;
import io.github.doriangrelu.ostore.domain.exception.BucketNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.ObjectLockedException;
import io.github.doriangrelu.ostore.domain.exception.ObjectNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.TransactionNotFoundException;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.Transaction;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectSizeLimit;
import io.github.doriangrelu.ostore.domain.model.vo.RangeRequest;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionPolicy;
import io.github.doriangrelu.ostore.domain.util.Identifiers;
import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import io.github.doriangrelu.ostore.driver.spi.model.BlobPath;
import io.github.doriangrelu.ostore.driver.spi.model.ByteRange;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Implémentation des cas d'usage des objets.
 *
 * <p>Ordre des écritures (ADR-0006) : une intention de purge du blob neuf est enregistrée et validée, puis le
 * contenu est écrit dans ce blob, puis les métadonnées sont enregistrées dans une {@link UnitOfWork} qui annule
 * l'intention. Si une étape échoue, la purge de l'orphelin est avancée ; si le serveur s'arrête entre les deux,
 * l'intention garde l'orphelin couvert jusqu'à son échéance.
 *
 * <p>Écritures transactionnelles (ADR-0016) : la transaction rejointe est vérifiée avant d'écrire le blob (échec
 * rapide), puis <b>verrouillée</b> au moment d'enregistrer l'objet, pour qu'aucune écriture ne la rejoigne
 * pendant sa clôture. Remplacement et suppression verrouillent ensuite la ligne de l'objet visé : toujours dans cet
 * ordre, celui du commit, ce qui exclut tout interblocage. Un objet en attente n'est remplacé, supprimé ni copié que dans sa propre transaction : le
 * validateur valide exactement ce qu'il a pu inspecter.
 */
public final class ObjectService implements ObjectUseCases {

    private final BucketRepository buckets;
    private final ObjectRepository objects;
    private final TransactionRepository transactions;
    private final BlobPurgeQueue purgeQueue;
    private final StorageDrivers drivers;
    private final UnitOfWork unitOfWork;
    private final TransactionPolicy policy;
    private final ObjectSizeLimit sizeLimit;
    private final Clock clock;

    public ObjectService(
            BucketRepository buckets,
            ObjectRepository objects,
            TransactionRepository transactions,
            BlobPurgeQueue purgeQueue,
            StorageDrivers drivers,
            UnitOfWork unitOfWork,
            TransactionPolicy policy,
            ObjectSizeLimit sizeLimit,
            Clock clock) {
        this.buckets = buckets;
        this.objects = objects;
        this.transactions = transactions;
        this.purgeQueue = purgeQueue;
        this.drivers = drivers;
        this.unitOfWork = unitOfWork;
        this.policy = policy;
        this.sizeLimit = sizeLimit;
        this.clock = clock;
    }

    @Override
    public StoredObject create(CreateObjectCommand command) {
        var bucket = bucketOf(command.bucket());
        var contentType = checkContent(command.contentLength(), command.contentType());
        checkBeforeWriting(command.transaction());
        var now = clock.instant();
        var content = writeContent(bucket, command.content(), command.contentLength(), contentType, now);
        return persistOrPurge(content, () -> {
            var transactionId = join(command.transaction(), now);
            return objects.insert(
                    StoredObject.create(bucket.id(), command.name(), content, command.metadata(), transactionId, now));
        });
    }

    @Override
    public StoredObject replace(ReplaceObjectCommand command) {
        var target = get(command.id(), null);
        ensureReplaceable(target, command.transaction());
        var contentType = checkContent(command.contentLength(), command.contentType());
        checkBeforeWriting(command.transaction());
        var now = clock.instant();
        var content =
                writeContent(bucketOf(target.bucketId()), command.content(), command.contentLength(), contentType, now);
        return persistOrPurge(content, () -> replaceLocked(command, content, now));
    }

    @Override
    public StoredObject copy(CopyObjectCommand command) {
        // Dans une transaction, la source est lue comme une lecture avec cette transaction : sa version en attente.
        var source = get(command.sourceId(), joinedTransaction(command.transaction()));
        ensureOwnedBy(source, command.transaction());
        // La limite a pu baisser depuis le dépôt de la source : vérifiée avant de lire son contenu.
        sizeLimit.check(source.size());
        var target = Optional.ofNullable(command.targetBucket())
                .map(this::bucketOf)
                .orElseGet(() -> bucketOf(source.bucketId()));
        checkBeforeWriting(command.transaction());
        var now = clock.instant();
        var content = copyContent(source, target, now);
        var name = command.name() != null ? command.name() : source.name();
        return persistOrPurge(content, () -> {
            var transactionId = join(command.transaction(), now);
            return objects.insert(
                    StoredObject.create(target.id(), name, content, source.metadata(), transactionId, now));
        });
    }

    @Override
    public StoredObject get(UUID id, @Nullable UUID transactionId) {
        var object = objects.find(id)
                .filter(found -> found.replaces() == null)
                .orElseThrow(() -> new ObjectNotFoundException(id));
        if (transactionId == null) {
            return object;
        }
        return objects.findPendingReplacement(id)
                .filter(replacement -> transactionId.equals(replacement.transactionId()))
                .orElse(object);
    }

    @Override
    public ObjectContent open(UUID id, Optional<RangeRequest> range, @Nullable UUID transactionId) {
        var object = get(id, transactionId);
        var resolved = range.map(request -> request.resolve(object.size()));
        var stream = read(object.blob(), resolved.map(r -> new ByteRange(r.start(), r.end())));
        return new ObjectContent(object, stream, resolved);
    }

    @Override
    public ObjectPage list(BucketName bucket, @Nullable String namePrefix, Optional<UUID> after, int limit) {
        int pageSize = Math.clamp(limit, 1, MAX_PAGE_SIZE);
        // Un élément de plus que la page : sa présence indique qu'il reste des objets.
        return ObjectPage.of(objects.list(bucketOf(bucket).id(), namePrefix, after, pageSize + 1), pageSize);
    }

    @Override
    public void delete(UUID id, @Nullable UUID transactionId) {
        var mode = TransactionMode.of(transactionId, null);
        var found = get(id, null);
        ensureOwnedBy(found, mode);
        unitOfWork.execute(() -> {
            // Verrous dans l'ordre du commit : retirer un objet de sa transaction exige qu'elle soit ouverte, et
            // verrouillée contre sa clôture ; puis l'objet, contre un remplacement préparé en même temps.
            if (found.isPending()) {
                lockOpen(Objects.requireNonNull(found.transactionId()), clock.instant());
            }
            var object = lockObject(id);
            ensureOwnedBy(object, mode);
            objects.findPendingReplacement(id).ifPresent(replacement -> {
                throw new ObjectLockedException(id);
            });
            objects.delete(object);
            return object;
        });
    }

    /**
     * Remplacement, sous verrou de la transaction concernée :
     *
     * <ul>
     *   <li>objet en attente : corrigé sur place, dans sa propre transaction (qui doit être ouverte) ;
     *   <li>objet validé, hors transaction : remplacé directement, sauf remplacement en attente ;
     *   <li>objet validé, en transaction : version en attente créée, ou mise à jour si la même transaction en a
     *       déjà une.
     * </ul>
     */
    private StoredObject replaceLocked(ReplaceObjectCommand command, StoredObject.Content content, Instant now) {
        // Verrous dans l'ordre du commit : la transaction rejointe d'abord, puis l'objet visé.
        var transactionId = join(command.transaction(), now);
        var current = lockObject(command.id());
        if (current.isPending()) {
            // Sa propre transaction, déjà verrouillée par join (seul mode accepté pour un objet en attente).
            ensureOwnedBy(current, command.transaction());
            return objects.replace(current.withContent(content, command.name(), command.metadata(), now));
        }
        var pending = objects.findPendingReplacement(current.id());
        if (transactionId == null) {
            pending.ifPresent(replacement -> {
                throw new ObjectLockedException(current.id());
            });
            return objects.replace(current.withContent(content, command.name(), command.metadata(), now));
        }
        if (pending.isPresent()) {
            var replacement = pending.get();
            if (!transactionId.equals(replacement.transactionId())) {
                throw new ObjectLockedException(current.id());
            }
            return objects.replace(replacement.withContent(content, command.name(), command.metadata(), now));
        }
        return objects.insert(
                current.pendingReplacement(content, command.name(), command.metadata(), transactionId, now));
    }

    /**
     * Un objet en attente n'est accessible en écriture que dans sa propre transaction (ADR-0016) ; un objet validé
     * l'est toujours.
     *
     * @throws ObjectLockedException si l'objet attend la validation d'une autre transaction que celle demandée
     */
    private static void ensureOwnedBy(StoredObject object, TransactionMode mode) {
        var owner = object.transactionId();
        if (object.isPending() && !Objects.equals(joinedTransaction(mode), owner)) {
            throw new ObjectLockedException(object.publicId());
        }
    }

    /**
     * Échec rapide avant d'envoyer le contenu d'un remplacement : l'objet visé, et son éventuel remplacement en
     * attente, doivent appartenir à la transaction demandée. Revérifié sous verrou à l'enregistrement.
     */
    private void ensureReplaceable(StoredObject target, TransactionMode mode) {
        ensureOwnedBy(target, mode);
        objects.findPendingReplacement(target.id()).ifPresent(replacement -> ensureOwnedBy(replacement, mode));
    }

    /** Transaction rejointe par l'écriture, {@code null} hors transaction ou en transaction implicite. */
    private static @Nullable UUID joinedTransaction(TransactionMode mode) {
        return mode instanceof TransactionMode.Join(UUID id) ? id : null;
    }

    /**
     * Échec rapide avant d'écrire un blob : taille annoncée dans la limite (ADR-0018), type de contenu
     * enregistrable.
     *
     * @return type de contenu retenu
     */
    private String checkContent(long contentLength, @Nullable String contentType) {
        sizeLimit.check(contentLength);
        return StoredObject.contentTypeOf(contentType);
    }

    /** Échec rapide avant d'écrire un blob : transaction rejointe ouverte, durée demandée valide. */
    private void checkBeforeWriting(TransactionMode mode) {
        switch (mode) {
            case TransactionMode.None _ -> {}
            case TransactionMode.Join(UUID id) ->
                transactions
                        .find(id)
                        .orElseThrow(() -> new TransactionNotFoundException(id))
                        .ensureOpen(clock.instant());
            case TransactionMode.Pending(var ttl) -> policy.resolve(ttl);
        }
    }

    /**
     * Transaction de l'écriture, à appeler dans la {@link UnitOfWork} : la transaction rejointe est verrouillée et
     * doit être ouverte ; en mode implicite, une transaction est créée.
     *
     * @return identifiant de la transaction, {@code null} hors transaction
     */
    private @Nullable UUID join(TransactionMode mode, Instant now) {
        return switch (mode) {
            case TransactionMode.None _ -> null;
            case TransactionMode.Join(UUID id) -> lockOpen(id, now).id();
            case TransactionMode.Pending(var ttl) ->
                transactions
                        .insert(Transaction.open(null, policy.resolve(ttl), now))
                        .id();
        };
    }

    /** Objet (jamais une ligne interne de remplacement) verrouillé jusqu'à la fin de l'unité de travail. */
    private StoredObject lockObject(UUID id) {
        return objects.lock(id)
                .filter(object -> object.replaces() == null)
                .orElseThrow(() -> new ObjectNotFoundException(id));
    }

    private Transaction lockOpen(UUID transactionId, Instant now) {
        var transaction =
                transactions.lock(transactionId).orElseThrow(() -> new TransactionNotFoundException(transactionId));
        transaction.ensureOpen(now);
        return transaction;
    }

    private Bucket bucketOf(BucketName name) {
        return buckets.findByName(name).orElseThrow(() -> new BucketNotFoundException(name));
    }

    /** Bucket d'un objet existant : il ne peut être supprimé tant qu'il contient l'objet. */
    private Bucket bucketOf(UUID bucketId) {
        return buckets.findById(bucketId)
                .orElseThrow(() -> new IllegalStateException("Bucket %s of an object is missing".formatted(bucketId)));
    }

    private InputStream read(BlobLocation location, Optional<ByteRange> range) {
        return drivers.driver(location.driverId()).read(new BlobPath(location.path()), range);
    }

    /**
     * Écrit un contenu dans un blob neuf, rangé selon la stratégie de chemins du driver, et vérifie sa taille.
     * En cas d'échec, le blob éventuellement écrit est planifié pour purge.
     */
    private StoredObject.Content writeContent(
            Bucket bucket, InputStream content, long expectedSize, String contentType, Instant now) {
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
        return new StoredObject.Content(location, metered.count(), metered.md5Hex(), contentType);
    }

    /**
     * Copie le contenu d'une source vers un blob neuf du bucket cible. Sur la même instance, le driver
     * copie lui-même s'il le sait (ADR-0018 §3) : le contenu ne transite pas par le serveur, et sa taille et son ETag
     * sont repris de la source. Sinon, ou entre deux instances, la copie se fait en flux.
     */
    private StoredObject.Content copyContent(StoredObject source, Bucket target, Instant now) {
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
                return new StoredObject.Content(location, source.size(), source.etag(), source.contentType());
            }
            // Rien n'a été écrit : l'intention de purge est sans objet (si le job l'a prise, il ne trouvera rien).
            purgeQueue.cancel(location);
        }
        try (var sourceContent = read(source.blob(), Optional.empty())) {
            return writeContent(target, sourceContent, source.size(), source.contentType(), now);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Avance la purge d'un blob orphelin après un échec. Si cela échoue aussi (base indisponible), son erreur est
     * jointe à l'erreur d'origine, qui reste celle remontée, et l'intention de purge garde son échéance.
     */
    private void purgeAfterFailure(BlobLocation location, RuntimeException failure) {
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
    private BlobLocation newLocation(Bucket bucket, Instant now) {
        var driverId = bucket.driverId();
        var storage = bucket.storage();
        var layout = drivers.layoutFor(driverId, storage.layout());
        var path = layout.pathOf(Identifiers.newId(now), now).value();
        return new BlobLocation(driverId, storage.location().resolve(path));
    }

    /** Enregistre les métadonnées dans une unité de travail ; en cas d'échec, le blob écrit est purgé. */
    private StoredObject persistOrPurge(StoredObject.Content written, Supplier<StoredObject> persistence) {
        try {
            return unitOfWork.execute(() -> {
                var stored = persistence.get();
                // Dans la même transaction que l'objet : l'intention de purge ne disparaît que s'il est enregistré.
                // Si le job l'a déjà prise en charge (dépôt plus long que le délai des orphelins), le blob est
                // peut-être
                // supprimé : l'objet n'est pas enregistré, le client recommence.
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
