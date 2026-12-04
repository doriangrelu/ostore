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

import io.github.doriangrelu.ostore.application.command.CompleteUploadCommand;
import io.github.doriangrelu.ostore.application.command.CreateObjectCommand;
import io.github.doriangrelu.ostore.application.command.PutPartCommand;
import io.github.doriangrelu.ostore.application.command.StartUploadCommand;
import io.github.doriangrelu.ostore.application.command.TransactionMode;
import io.github.doriangrelu.ostore.application.port.in.ObjectUseCases;
import io.github.doriangrelu.ostore.application.port.in.TransactionUseCases;
import io.github.doriangrelu.ostore.application.port.in.UploadUseCases;
import io.github.doriangrelu.ostore.application.port.out.BlobPurgeQueue;
import io.github.doriangrelu.ostore.application.port.out.BucketRepository;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.port.out.TransactionRepository;
import io.github.doriangrelu.ostore.application.port.out.UnitOfWork;
import io.github.doriangrelu.ostore.application.port.out.UploadRepository;
import io.github.doriangrelu.ostore.application.result.UploadDetails;
import io.github.doriangrelu.ostore.domain.exception.InvalidPartListException;
import io.github.doriangrelu.ostore.domain.exception.ObjectNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.UploadClosedException;
import io.github.doriangrelu.ostore.domain.exception.UploadNotFoundException;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.Transaction;
import io.github.doriangrelu.ostore.domain.model.Upload;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectSizeLimit;
import io.github.doriangrelu.ostore.domain.model.vo.PartList;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus;
import io.github.doriangrelu.ostore.domain.model.vo.UploadPolicy;
import io.github.doriangrelu.ostore.domain.model.vo.UploadStatus;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Implémentation des envois en plusieurs parties (ADR-0010).
 *
 * <p>Au démarrage, l'objet est enregistré par le chemin d'écriture ordinaire ({@link ObjectUseCases#create}), avec un
 * contenu vide : c'est une ligne {@code PENDING} de la transaction de l'envoi, à laquelle s'appliquent les règles
 * d'ADR-0016 (visibilité, annulation, expiration). Chaque partie est un blob ordinaire, écrit par {@link BlobWriter}
 * hors de tout verrou, puis enregistrée sous le verrou de l'envoi : des parties envoyées en parallèle sont
 * enregistrées l'une après l'autre, et la dernière d'un même numéro l'emporte.
 *
 * <p>La finalisation assemble les parties hors de tout verrou de base, dans un blob neuf, puis, dans une
 * {@link UnitOfWork} : verrous de la transaction, de l'envoi et de l'objet (ordre du commit), contenu de l'objet
 * renseigné, envoi finalisé, parties purgées, et, sans en-tête transactionnel au démarrage, transaction validée.
 */
public final class UploadService implements UploadUseCases {

    private final UploadRepository uploads;
    private final ObjectUseCases objectUseCases;
    private final TransactionUseCases transactionUseCases;
    private final BucketRepository buckets;
    private final ObjectRepository objects;
    private final TransactionRepository transactions;
    private final BlobPurgeQueue purgeQueue;
    private final UnitOfWork unitOfWork;
    private final UploadPolicy policy;
    private final ObjectSizeLimit sizeLimit;
    private final Clock clock;
    private final BlobWriter writer;

    public UploadService(
            UploadRepository uploads,
            ObjectUseCases objectUseCases,
            TransactionUseCases transactionUseCases,
            BucketRepository buckets,
            ObjectRepository objects,
            TransactionRepository transactions,
            BlobPurgeQueue purgeQueue,
            StorageDrivers drivers,
            UnitOfWork unitOfWork,
            UploadPolicy policy,
            ObjectSizeLimit sizeLimit,
            Clock clock) {
        this.uploads = uploads;
        this.objectUseCases = objectUseCases;
        this.transactionUseCases = transactionUseCases;
        this.buckets = buckets;
        this.objects = objects;
        this.transactions = transactions;
        this.purgeQueue = purgeQueue;
        this.unitOfWork = unitOfWork;
        this.policy = policy;
        this.sizeLimit = sizeLimit;
        this.clock = clock;
        this.writer = new BlobWriter(drivers, purgeQueue, unitOfWork);
    }

    /**
     * L'objet est créé par le chemin ordinaire, dans ses propres unités de travail (l'écriture de son blob vide ne se
     * fait jamais sous une transaction SQL), puis l'envoi est enregistré. Si ce dernier enregistrement échoue, l'objet
     * en attente est retiré de sa transaction.
     */
    @Override
    public UploadDetails start(StartUploadCommand command) {
        policy.ensureEnabled();
        // Sans en-tête : une transaction interne, propre à l'envoi, validée par la finalisation.
        boolean autoCommit = command.transaction() instanceof TransactionMode.None;
        var mode = autoCommit ? new TransactionMode.Pending(policy.defaultTtl()) : command.transaction();
        var object = objectUseCases.create(new CreateObjectCommand(
                command.bucket(),
                command.name(),
                0,
                command.contentType(),
                command.metadata(),
                mode,
                InputStream.nullInputStream()));
        var transactionId = Objects.requireNonNull(object.transactionId(), "a pending object has a transaction");
        try {
            var upload = uploads.insert(
                    Upload.startNew(object.bucketId(), object.id(), transactionId, autoCommit, clock.instant()));
            return details(upload, List.of());
        } catch (RuntimeException e) {
            discard(object.id(), transactionId, mode instanceof TransactionMode.Pending, e);
            throw e;
        }
    }

    @Override
    public UploadPart putPart(PutPartCommand command) {
        policy.ensureEnabled();
        UploadPart.checkNumber(command.partNumber());
        var upload = find(command.uploadId());
        var now = clock.instant();
        ensureAccepting(upload, now);
        // Échec rapide avant d'écrire : la partie, puis la somme avec les autres parties reçues (ADR-0018).
        sizeLimit.check(command.contentLength());
        checkTotal(upload.id(), command.partNumber(), command.contentLength());
        var content = writer.write(
                bucketOf(upload), command.content(), command.contentLength(), StoredObject.DEFAULT_CONTENT_TYPE, now);
        var part = new UploadPart(command.partNumber(), content.blob(), content.size(), content.etag(), now);
        return writer.persistOrPurge(content, () -> {
            // Revérifié sous le verrou de l'envoi : finalisé ou abandonné entre-temps, ou limite atteinte, la partie
            // est purgée.
            ensureAccepting(lock(upload.id()), clock.instant());
            checkTotal(upload.id(), part.partNumber(), part.size());
            uploads.upsertPart(upload.id(), part).ifPresent(replaced -> purgeQueue.schedule(replaced.blob()));
            return part;
        });
    }

    @Override
    public UploadDetails get(UUID uploadId) {
        policy.ensureEnabled();
        return details(find(uploadId), uploads.parts(uploadId));
    }

    @Override
    public StoredObject complete(CompleteUploadCommand command) {
        policy.ensureEnabled();
        var upload = find(command.uploadId());
        ensureAccepting(upload, clock.instant());
        var assembled = partList(upload.id(), command.parts());
        sizeLimit.check(assembled.size());
        var pending = objects.find(upload.objectId()).orElseThrow(() -> new ObjectNotFoundException(upload.objectId()));
        var blobs = assembled.parts().stream().map(UploadPart::blob).toList();
        var content = writer.compose(
                bucketOf(upload), blobs, assembled.size(), assembled.etag(), pending.contentType(), clock.instant());
        return writer.persistOrPurge(content, () -> completeLocked(upload, command, assembled, content));
    }

    @Override
    public void abort(UUID uploadId) {
        policy.ensureEnabled();
        var upload = find(uploadId);
        unitOfWork.execute(() -> {
            // Verrous dans l'ordre du commit : la transaction, puis l'envoi.
            lockTransaction(upload);
            var current = lock(uploadId);
            if (current.status() == UploadStatus.ABORTED) {
                return current;
            }
            current.ensureOpen();
            uploads.markAborted(uploadId);
            purgeParts(uploadId);
            if (upload.autoCommit()) {
                // Transaction interne : son annulation retire l'objet en attente et purge son blob.
                transactionUseCases.rollback(upload.transactionId());
            } else {
                // Transaction du client : seul l'objet de l'envoi en est retiré, elle reste ouverte.
                objects.lock(upload.objectId()).filter(StoredObject::isPending).ifPresent(objects::delete);
            }
            return current;
        });
    }

    /** Fin de la finalisation, sous verrous, dans l'unité de travail qui enregistre le blob assemblé. */
    private StoredObject completeLocked(
            Upload upload, CompleteUploadCommand command, PartList assembled, StoredObject.Content content) {
        var now = clock.instant();
        // Verrous dans l'ordre du commit : la transaction, puis l'envoi, puis l'objet.
        if (lockTransaction(upload).statusAt(now) != TransactionStatus.OPEN) {
            throw UploadClosedException.transactionClosed(upload.id());
        }
        lock(upload.id()).ensureOpen();
        // Une partie renvoyée pendant l'assemblage n'est pas celle qui a été assemblée.
        if (!partList(upload.id(), command.parts()).equals(assembled)) {
            throw new InvalidPartListException("a part was sent again during the assembly");
        }
        var object = objects.lock(upload.objectId()).orElseThrow(() -> new ObjectNotFoundException(upload.objectId()));
        // Le blob vide enregistré au démarrage est planifié pour purge par le remplacement.
        objects.replace(object.withContent(content, null, object.metadata(), now));
        uploads.markCompleted(upload.id());
        purgeParts(upload.id());
        if (upload.autoCommit()) {
            transactionUseCases.commit(upload.transactionId());
        }
        return objects.find(upload.objectId()).orElseThrow(() -> new ObjectNotFoundException(upload.objectId()));
    }

    /** Liste finale vérifiée contre les parties reçues. */
    private PartList partList(UUID uploadId, List<PartList.Requested> requested) {
        var received =
                uploads.parts(uploadId).stream().collect(Collectors.toMap(UploadPart::partNumber, Function.identity()));
        return PartList.of(requested, received, policy.minPartSize());
    }

    /** Taille de l'objet si la partie était enregistrée : bornée par la taille maximale d'un objet. */
    private void checkTotal(UUID uploadId, int partNumber, long partSize) {
        sizeLimit.check(uploads.receivedSize(uploadId, partNumber) + partSize);
    }

    /** Parties retirées de l'envoi clos, leurs blobs planifiés pour purge. */
    private void purgeParts(UUID uploadId) {
        uploads.deleteParts(uploadId).forEach(part -> purgeQueue.schedule(part.blob()));
    }

    /**
     * Un envoi n'accepte une partie ou sa finalisation que s'il est ouvert, et sa transaction aussi.
     *
     * @throws UploadClosedException sinon
     */
    private void ensureAccepting(Upload upload, Instant now) {
        upload.ensureOpen();
        var transaction = transactions
                .find(upload.transactionId())
                .orElseThrow(() -> UploadClosedException.transactionClosed(upload.id()));
        if (transaction.statusAt(now) != TransactionStatus.OPEN) {
            throw UploadClosedException.transactionClosed(upload.id());
        }
    }

    /**
     * Défait le démarrage d'un envoi dont l'enregistrement a échoué ; l'erreur d'origine reste. Une transaction ouverte
     * pour l'envoi (sans en-tête ou avec {@code X-OStore-Pending-Ttl}) est annulée, ce qui retire l'objet ; dans une
     * transaction du client, seul l'objet en est retiré.
     */
    private void discard(UUID objectId, UUID transactionId, boolean ownTransaction, RuntimeException failure) {
        try {
            if (ownTransaction) {
                transactionUseCases.rollback(transactionId);
            } else {
                objectUseCases.delete(objectId, transactionId);
            }
        } catch (RuntimeException discardFailure) {
            failure.addSuppressed(discardFailure);
        }
    }

    private UploadDetails details(Upload upload, List<UploadPart> parts) {
        var transaction = transactions
                .find(upload.transactionId())
                .orElseThrow(
                        () -> new IllegalStateException("Transaction of upload %s is missing".formatted(upload.id())));
        return new UploadDetails(upload, transaction.expiresAt(), policy.minPartSize(), parts);
    }

    private Upload find(UUID uploadId) {
        return uploads.find(uploadId).orElseThrow(() -> new UploadNotFoundException(uploadId));
    }

    private Upload lock(UUID uploadId) {
        return uploads.lock(uploadId).orElseThrow(() -> new UploadNotFoundException(uploadId));
    }

    private Transaction lockTransaction(Upload upload) {
        return transactions
                .lock(upload.transactionId())
                .orElseThrow(
                        () -> new IllegalStateException("Transaction of upload %s is missing".formatted(upload.id())));
    }

    /** Bucket de l'objet d'un envoi : il ne peut être supprimé tant qu'il contient l'objet en attente. */
    private Bucket bucketOf(Upload upload) {
        return buckets.findById(upload.bucketId())
                .orElseThrow(() ->
                        new IllegalStateException("Bucket %s of an upload is missing".formatted(upload.bucketId())));
    }
}
