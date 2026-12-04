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
package io.github.doriangrelu.ostore.it.scenario;

import static io.github.doriangrelu.ostore.it.support.IntegrationScenario.problemOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.awaitility.Awaitility.await;

import io.github.doriangrelu.ostore.contract.dto.CompleteUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.CompletedPart;
import io.github.doriangrelu.ostore.contract.dto.CopyObjectRequest;
import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.ObjectStatus;
import io.github.doriangrelu.ostore.contract.dto.ObjectSummaryResponse;
import io.github.doriangrelu.ostore.contract.dto.PartResponse;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.TransactionStatus;
import io.github.doriangrelu.ostore.contract.dto.UploadStatus;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Scénarios « envoi en plusieurs parties » de bout en bout (ADR-0010) : parties en désordre, en parallèle, renvoyées,
 * assemblées en un seul contenu lu comme celui d'un dépôt simple ; modes transactionnels (ADR-0016) ; abandon ;
 * listes et parties invalides.
 */
public interface MultipartScenarios extends IntegrationScenario {

    int MIB = 1024 * 1024;
    long SEED = 61;
    Duration TIMEOUT = Duration.ofSeconds(30);
    StartUploadRequest NO_DETAILS = new StartUploadRequest(null, null, null);

    @Test
    default void should_upload_parts_out_of_order_and_read_the_assembled_object() throws IOException {
        var bucket = newBucket();
        var whole = SyntheticContent.slice(SEED, 0, 12L * MIB + 100 * 1024 - 1);

        // Given : un envoi démarré sans en-tête, avec nom, type et métadonnées
        var upload =
                uploads().start(bucket, new StartUploadRequest("movie.mp4", "video/mp4", Map.of("origin", "camera")));
        assertThat(upload.status()).isEqualTo(UploadStatus.OPEN);
        assertThat(upload.minPartSize()).isEqualTo(5L * MIB);
        assertThat(upload.parts()).isEmpty();
        assertThat(objects().metadata(upload.objectId()).status()).isEqualTo(ObjectStatus.PENDING);

        // When : les parties arrivent dans le désordre (6 Mio, 6 Mio, 100 Kio)
        var part3 = uploads().putPart(upload.uploadId(), 3, slice(whole, 12 * MIB, whole.length));
        var part1 = uploads().putPart(upload.uploadId(), 1, slice(whole, 0, 6 * MIB));
        var part2 = uploads().putPart(upload.uploadId(), 2, slice(whole, 6 * MIB, 12 * MIB));

        // Then : l'envoi les liste par numéro
        assertThat(uploads().get(upload.uploadId()).parts())
                .extracting(PartResponse::partNumber, PartResponse::size)
                .containsExactly(tuple(1, 6L * MIB), tuple(2, 6L * MIB), tuple(3, 100L * 1024));

        // When : il est finalisé
        var object = uploads().complete(upload.uploadId(), part1, part2, part3);

        // Then : un objet actif, de la taille des parties, ETag multipart, lu comme un dépôt simple
        assertThat(object.id()).isEqualTo(upload.objectId());
        assertThat(object.status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(object.size()).isEqualTo(whole.length);
        assertThat(object.etag()).endsWith("-3");
        assertThat(object.name()).isEqualTo("movie.mp4");
        assertThat(object.contentType()).isEqualTo("video/mp4");
        assertThat(object.metadata()).containsEntry("origin", "camera");
        assertThat(objects().read(object.id())).isEqualTo(whole);
        var start = 6 * MIB - 10;
        var end = 6 * MIB + 9;
        try (var range = objects()
                .content(object.id(), "bytes=%d-%d".formatted(start, end))
                .getBody()
                .getInputStream()) {
            assertThat(range.readAllBytes()).isEqualTo(slice(whole, start, end + 1));
        }
        assertThat(objects().list(bucket, null, 1000, null).objects())
                .extracting(ObjectSummaryResponse::id)
                .containsExactly(object.id());
        assertThat(transactions().get(upload.transactionId()).status()).isEqualTo(TransactionStatus.COMMITTED);
        assertThat(uploads().get(upload.uploadId()).status()).isEqualTo(UploadStatus.COMPLETED);
    }

    @Test
    default void should_accept_parts_in_parallel_and_keep_the_last_resent_part() throws Exception {
        var bucket = newBucket();
        var upload = uploads().start(bucket, NO_DETAILS);
        var id = upload.uploadId();
        // Sept parties de 5 Mio et une dernière de 1 Kio ; la partie 2 a une autre version, envoyée en même temps.
        var parts = new ArrayList<byte[]>();
        for (int number = 1; number <= 8; number++) {
            long size = number < 8 ? 5L * MIB : 1024;
            parts.add(SyntheticContent.slice(SEED + number, 0, size - 1));
        }
        var otherPart2 = SyntheticContent.slice(SEED + 100, 0, 5L * MIB - 1);

        // When : les parties et les deux versions de la partie 2 sont envoyées par 4 fils en parallèle
        var sends = new ArrayList<Callable<PartResponse>>();
        for (int number = 1; number <= 8; number++) {
            var partNumber = number;
            sends.add(() -> uploads().putPart(id, partNumber, parts.get(partNumber - 1)));
        }
        sends.add(() -> uploads().putPart(id, 2, otherPart2));
        List<PartResponse> sent;
        try (var executor = Executors.newFixedThreadPool(4)) {
            sent = executor.invokeAll(sends).stream()
                    .map(MultipartScenarios::result)
                    .toList();
        }

        // Then : chaque numéro est enregistré une fois ; la partie 2 retenue est l'une des deux versions
        var received = uploads().get(id).parts();
        assertThat(received).extracting(PartResponse::partNumber).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
        var kept = received.get(1);
        var lost = sent.get(1).etag().equals(kept.etag()) ? sent.get(8) : sent.get(1);
        assertThat(List.of(sent.get(1).etag(), sent.get(8).etag())).contains(kept.etag());
        var keptContent = kept.etag().equals(sent.get(1).etag()) ? parts.get(1) : otherPart2;

        // And : la version perdue n'est plus finalisable
        var withLost = new ArrayList<>(received);
        withLost.set(1, lost);
        assertThat(problemOf(() -> uploads().complete(id, withLost.toArray(PartResponse[]::new))))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "INVALID_PART_LIST");

        // When : la partie 5 est renvoyée, et une partie 9 reçue mais laissée hors de la liste finale
        var replacedBlob = storage().partBlobsOf(id).get(4);
        var part5 = uploads().putPart(id, 5, parts.get(4));
        uploads().putPart(id, 9, SyntheticContent.slice(SEED + 9, 0, 99));

        // Then : le blob de la partie remplacée est purgé
        await().atMost(TIMEOUT).until(() -> !storage().exists(replacedBlob));

        // When : l'envoi est finalisé avec les parties 1 à 8
        var partBlobs = storage().partBlobsOf(id);
        var finalList = new ArrayList<>(received);
        finalList.set(4, part5);
        var object = uploads().complete(id, finalList.toArray(PartResponse[]::new));

        // Then : la partie 2 lue est celle retenue, et toutes les parties, listées ou non, sont purgées
        assertThat(object.size()).isEqualTo(7L * 5 * MIB + 1024);
        assertThat(object.etag()).endsWith("-8");
        try (var range = objects()
                .content(object.id(), "bytes=%d-%d".formatted(5 * MIB, 10 * MIB - 1))
                .getBody()
                .getInputStream()) {
            assertThat(range.readAllBytes()).isEqualTo(keptContent);
        }
        assertThat(partBlobs).hasSize(9);
        await().atMost(TIMEOUT)
                .until(() -> partBlobs.stream().noneMatch(blob -> storage().exists(blob)));
    }

    @Test
    default void should_leave_the_object_pending_with_a_pending_ttl() {
        var bucket = newBucket();
        var content = SyntheticContent.slice(SEED, 0, 1023);

        // Given : un envoi dans une transaction implicite de 10 minutes
        var upload = uploads().start(bucket, null, "PT10M", new StartUploadRequest("report.pdf", null, null));
        var part = uploads().putPart(upload.uploadId(), 1, content);

        // When : il est finalisé
        var object = uploads().complete(upload.uploadId(), part);

        // Then : l'objet attend la validation, absent de la liste du bucket
        assertThat(object.status()).isEqualTo(ObjectStatus.PENDING);
        assertThat(object.transactionId()).isEqualTo(upload.transactionId());
        assertThat(objects().list(bucket, null, 1000, null).objects()).isEmpty();

        // When : la transaction est validée
        transactions().commit(upload.transactionId());

        // Then : il est actif et lisible
        assertThat(objects().metadata(object.id()).status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(objects().read(object.id())).isEqualTo(content);
    }

    @Test
    default void should_join_an_open_transaction() {
        var bucket = newBucket();
        var transaction = transactions().open(Duration.ofMinutes(5));

        // Given : un envoi qui rejoint la transaction, finalisé
        var upload = uploads().start(bucket, transaction.id(), null, NO_DETAILS);
        assertThat(upload.transactionId()).isEqualTo(transaction.id());
        var part = uploads().putPart(upload.uploadId(), 1, SyntheticContent.slice(SEED, 0, 2047));
        var partBlobs = storage().partBlobsOf(upload.uploadId());
        var object = uploads().complete(upload.uploadId(), part);
        assertThat(object.status()).isEqualTo(ObjectStatus.PENDING);
        assertThat(object.transactionId()).isEqualTo(transaction.id());
        var assembled = storage().blobOf(object.id());

        // When : la transaction est annulée
        transactions().rollback(transaction.id());

        // Then : l'objet a disparu, blobs des parties et blob assemblé purgés
        assertThat(problemOf(() -> objects().metadata(object.id())).code()).isEqualTo("OBJECT_NOT_FOUND");
        var blobs = new ArrayList<BlobLocation>(partBlobs);
        blobs.add(assembled);
        await().atMost(TIMEOUT)
                .until(() -> blobs.stream().noneMatch(blob -> storage().exists(blob)));
    }

    @Test
    default void should_discard_an_aborted_upload() {
        var bucket = newBucket();
        var upload = uploads().start(bucket, NO_DETAILS);
        uploads().putPart(upload.uploadId(), 1, SyntheticContent.slice(SEED, 0, 5L * MIB - 1));
        uploads().putPart(upload.uploadId(), 2, SyntheticContent.slice(SEED, 0, 99));
        var partBlobs = storage().partBlobsOf(upload.uploadId());

        // When : l'envoi est abandonné (deux fois : sans effet la seconde)
        uploads().abort(upload.uploadId());
        uploads().abort(upload.uploadId());

        // Then : l'objet a disparu, les parties sont purgées, la transaction interne est annulée
        assertThat(problemOf(() -> objects().metadata(upload.objectId())).code())
                .isEqualTo("OBJECT_NOT_FOUND");
        await().atMost(TIMEOUT)
                .until(() -> partBlobs.stream().noneMatch(blob -> storage().exists(blob)));
        var aborted = uploads().get(upload.uploadId());
        assertThat(aborted.status()).isEqualTo(UploadStatus.ABORTED);
        assertThat(aborted.parts()).isEmpty();
        assertThat(transactions().get(upload.transactionId()).status()).isEqualTo(TransactionStatus.ROLLED_BACK);

        // And : il n'accepte plus de partie ; un envoi inconnu est introuvable
        assertThat(problemOf(() -> uploads().putPart(upload.uploadId(), 3, new byte[] {1})))
                .extracting(Problem::status, Problem::code)
                .containsExactly(409, "UPLOAD_CLOSED");
        assertThat(problemOf(() -> uploads().get(UUID.randomUUID())))
                .extracting(Problem::status, Problem::code)
                .containsExactly(404, "UPLOAD_NOT_FOUND");
    }

    @Test
    default void should_refuse_invalid_parts_and_lists() {
        var upload = uploads().start(newBucket(), NO_DETAILS);
        var id = upload.uploadId();

        // Then : un numéro hors de 1 à 10 000 est refusé
        assertThat(problemOf(() -> uploads().putPart(id, 0, new byte[] {1})))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "INVALID_PART_NUMBER");
        assertThat(problemOf(() -> uploads().putPart(id, 10_001, new byte[] {1}))
                        .code())
                .isEqualTo("INVALID_PART_NUMBER");

        // And : une partie autre que la dernière sous la taille minimale est refusée à la finalisation
        var small = uploads().putPart(id, 1, SyntheticContent.slice(SEED, 0, 5L * MIB - 2));
        var last = uploads().putPart(id, 2, new byte[] {1, 2, 3});
        assertThat(problemOf(() -> uploads().complete(id, small, last)))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "PART_TOO_SMALL");

        // And : un ETag différent de celui reçu, ou une liste non croissante, est refusé
        var wrongEtag = new CompleteUploadRequest(List.of(new CompletedPart(2, small.etag())));
        assertThat(problemOf(() -> uploads().complete(id, wrongEtag)))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "INVALID_PART_LIST");
        assertThat(problemOf(() -> uploads().complete(id, last, small)).code()).isEqualTo("INVALID_PART_LIST");

        // And : une liste avec un élément nul, ou de plus de 10 000 parties, est refusée par la validation
        var withNull = new CompleteUploadRequest(Arrays.asList(new CompletedPart(2, last.etag()), null));
        assertThat(problemOf(() -> uploads().complete(id, withNull)).status()).isEqualTo(400);
        var tooLong = new CompleteUploadRequest(IntStream.rangeClosed(1, 10_001)
                .mapToObj(number -> new CompletedPart(number, last.etag()))
                .toList());
        assertThat(problemOf(() -> uploads().complete(id, tooLong)).status()).isEqualTo(400);

        // And : l'envoi reste ouvert, la partie 2 seule est finalisable
        assertThat(uploads().complete(id, last).size()).isEqualTo(3);

        // And : une fois finalisé, il n'accepte plus de partie
        assertThat(problemOf(() -> uploads().putPart(id, 3, new byte[] {1})))
                .extracting(Problem::status, Problem::code)
                .containsExactly(409, "UPLOAD_CLOSED");
    }

    @Test
    default void should_keep_a_pending_ttl_transaction_open_when_its_upload_is_aborted() {
        var bucket = newBucket();
        var upload = uploads().start(bucket, null, "PT10M", NO_DETAILS);
        uploads().putPart(upload.uploadId(), 1, SyntheticContent.slice(SEED, 0, 99));
        var partBlobs = storage().partBlobsOf(upload.uploadId());

        // When : l'envoi démarré avec X-OStore-Pending-Ttl est abandonné
        uploads().abort(upload.uploadId());

        // Then : l'objet en attente est retiré, ses parties purgées, mais la transaction reste ouverte
        assertThat(uploads().get(upload.uploadId()).status()).isEqualTo(UploadStatus.ABORTED);
        assertThat(problemOf(() -> objects().metadata(upload.objectId(), upload.transactionId()))
                        .code())
                .isEqualTo("OBJECT_NOT_FOUND");
        assertThat(transactions().get(upload.transactionId()).status()).isEqualTo(TransactionStatus.OPEN);
        await().atMost(TIMEOUT)
                .until(() -> partBlobs.stream().noneMatch(blob -> storage().exists(blob)));
    }

    @Test
    default void should_keep_the_joined_transaction_and_its_other_objects_when_an_upload_is_aborted() {
        var bucket = newBucket();
        var transaction = transactions().open(Duration.ofMinutes(5));
        var other = objects().createIn(transaction.id(), bucket, "other.txt", new byte[] {1, 2});

        // Given : un envoi qui rejoint la transaction, où un autre objet attend déjà
        var upload = uploads().start(bucket, transaction.id(), null, NO_DETAILS);
        uploads().putPart(upload.uploadId(), 1, SyntheticContent.slice(SEED, 0, 99));

        // When : l'envoi est abandonné
        uploads().abort(upload.uploadId());

        // Then : seul son objet est retiré ; la transaction reste ouverte avec l'autre objet
        assertThat(problemOf(() -> objects().metadata(upload.objectId(), transaction.id()))
                        .code())
                .isEqualTo("OBJECT_NOT_FOUND");
        assertThat(transactions().get(transaction.id()).status()).isEqualTo(TransactionStatus.OPEN);
        assertThat(objects().read(other.id(), transaction.id())).containsExactly(1, 2);

        // And : le commit de la transaction rend l'autre objet actif
        assertThat(transactions().commit(transaction.id()).status()).isEqualTo(TransactionStatus.COMMITTED);
        assertThat(objects().metadata(other.id()).status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(objects().read(other.id())).containsExactly(1, 2);
    }

    @Test
    default void should_keep_the_current_content_when_a_replacement_upload_is_aborted() {
        var v1 = SyntheticContent.slice(SEED, 0, 1023);
        var document = objects().create(newBucket(), "contract.pdf", "application/pdf", v1);
        var v1Blob = storage().blobOf(document.id());
        var upload = uploads().startReplacement(document.id(), NO_DETAILS);
        uploads().putPart(upload.uploadId(), 1, SyntheticContent.slice(SEED + 1, 0, 99));

        // When : le remplacement en plusieurs parties est abandonné
        uploads().abort(upload.uploadId());

        // Then : l'objet garde son contenu actuel, actif, même ETag, même blob
        var current = objects().metadata(document.id());
        assertThat(current.status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(current.etag()).isEqualTo(document.etag());
        assertThat(objects().read(document.id())).isEqualTo(v1);
        assertThat(storage().blobOf(document.id())).isEqualTo(v1Blob);
        assertThat(storage().exists(v1Blob)).isTrue();

        // And : il n'est plus verrouillé, un remplacement simple passe
        assertThat(objects()
                        .replace(document.id(), "text/plain", new byte[] {9})
                        .size())
                .isEqualTo(1);
    }

    @Test
    default void should_copy_an_assembled_object_to_a_bucket_on_another_driver() {
        var whole = SyntheticContent.slice(SEED, 0, 5L * MIB + 999);
        var upload = uploads().start(newBucket(), new StartUploadRequest("archive.bin", null, null));
        var first = uploads().putPart(upload.uploadId(), 1, slice(whole, 0, 5 * MIB));
        var last = uploads().putPart(upload.uploadId(), 2, slice(whole, 5 * MIB, whole.length));
        var original = uploads().complete(upload.uploadId(), first, last);
        var archive = uniqueBucketName();
        rest().create(new CreateBucketRequest(archive, "archive"));

        // When : l'objet assemblé est copié sur un autre driver (copie en flux par le serveur)
        var copy = objects().copy(original.id(), new CopyObjectRequest(archive, null));

        // Then : même contenu, même ETag multipart
        assertThat(copy.etag()).isEqualTo(original.etag()).endsWith("-2");
        assertThat(copy.size()).isEqualTo(whole.length);
        assertThat(objects().read(copy.id())).isEqualTo(whole);
    }

    @Test
    default void should_replace_an_object_in_parts() {
        var v1 = SyntheticContent.slice(SEED, 0, 1023);
        var document = objects().create(newBucket(), "contract.pdf", "application/pdf", v1);
        var v1Blob = storage().blobOf(document.id());
        var whole = SyntheticContent.slice(SEED + 1, 0, 5L * MIB + 99);

        // Given : un remplacement en plusieurs parties, démarré sans en-tête
        var upload = uploads()
                .startReplacement(document.id(), new StartUploadRequest(null, "application/pdf", Map.of("rev", "2")));
        assertThat(upload.objectId()).isEqualTo(document.id());
        var first = uploads().putPart(upload.uploadId(), 1, slice(whole, 0, 5 * MIB));

        // Then : pendant l'envoi, la lecture sert v1 et un remplacement simple est refusé
        assertThat(objects().read(document.id())).isEqualTo(v1);
        assertThat(problemOf(() -> objects().replace(document.id(), "text/plain", new byte[] {1})))
                .extracting(Problem::status, Problem::code)
                .containsExactly(409, "OBJECT_LOCKED");

        // When : il est finalisé
        var last = uploads().putPart(upload.uploadId(), 2, slice(whole, 5 * MIB, whole.length));
        var object = uploads().complete(upload.uploadId(), first, last);

        // Then : même objet, nouveau contenu, ETag multipart, nom conservé ; l'ancien blob est purgé
        assertThat(object.id()).isEqualTo(document.id());
        assertThat(object.status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(object.etag()).endsWith("-2");
        assertThat(object.size()).isEqualTo(whole.length);
        assertThat(object.name()).isEqualTo("contract.pdf");
        assertThat(object.metadata()).containsExactly(Map.entry("rev", "2"));
        assertThat(objects().read(document.id())).isEqualTo(whole);
        assertThat(transactions().get(upload.transactionId()).status()).isEqualTo(TransactionStatus.COMMITTED);
        await().atMost(TIMEOUT).until(() -> !storage().exists(v1Blob));
    }

    @Test
    default void should_lock_the_target_at_start() {
        var document = objects().create(newBucket(), "contract.pdf", "application/pdf", new byte[] {1});
        var other = transactions().open(Duration.ofMinutes(5));
        objects().replaceIn(other.id(), document.id(), new byte[] {2});

        // Then : un remplacement en attente dans une autre transaction verrouille l'objet, avant toute partie
        assertThat(problemOf(() -> uploads().startReplacement(document.id(), NO_DETAILS)))
                .extracting(Problem::status, Problem::code)
                .containsExactly(409, "OBJECT_LOCKED");

        // And : une fois cette transaction annulée, le remplacement en plusieurs parties démarre
        transactions().rollback(other.id());
        assertThat(uploads().startReplacement(document.id(), NO_DETAILS).status())
                .isEqualTo(UploadStatus.OPEN);
    }

    @Test
    default void should_refuse_commit_and_content_while_uploading() {
        var bucket = newBucket();
        var v1 = new byte[] {1, 2, 3};
        var document = objects().create(bucket, "contract.pdf", "application/pdf", v1);
        var transaction = transactions().open(Duration.ofMinutes(5));

        // Given : un nouvel objet et un remplacement envoyés en plusieurs parties dans la transaction
        var created = uploads().start(bucket, transaction.id(), null, NO_DETAILS);
        var createdPart = uploads().putPart(created.uploadId(), 1, new byte[] {4, 5});
        var replacement = uploads().startReplacement(document.id(), transaction.id(), null, NO_DETAILS);
        var id = created.objectId();

        // Then : la transaction ne peut être validée et reste ouverte
        assertThat(problemOf(() -> transactions().commit(transaction.id())))
                .extracting(Problem::status, Problem::code)
                .containsExactly(409, "UPLOAD_IN_PROGRESS");
        assertThat(transactions().get(transaction.id()).status()).isEqualTo(TransactionStatus.OPEN);

        // And : le contenu de l'objet en attente ne peut être lu, copié, remplacé ni l'objet supprimé
        assertThat(problemOf(() -> objects().read(id, transaction.id())))
                .extracting(Problem::status, Problem::code)
                .containsExactly(409, "UPLOAD_IN_PROGRESS");
        assertThat(problemOf(() -> objects().copyIn(transaction.id(), id, new CopyObjectRequest(null, null)))
                        .code())
                .isEqualTo("UPLOAD_IN_PROGRESS");
        assertThat(problemOf(() -> objects().replaceIn(transaction.id(), id, new byte[] {6}))
                        .code())
                .isEqualTo("UPLOAD_IN_PROGRESS");
        assertThat(problemOf(() -> objects().delete(id, transaction.id())).code())
                .isEqualTo("UPLOAD_IN_PROGRESS");

        // And : ses métadonnées restent lisibles
        var pending = objects().metadata(id, transaction.id());
        assertThat(pending.size()).isZero();
        assertThat(pending.status()).isEqualTo(ObjectStatus.PENDING);

        // And : l'objet remplacé sert v1 sans en-tête, et sa version en attente est refusée dans la transaction
        assertThat(objects().read(document.id())).isEqualTo(v1);
        assertThat(problemOf(() -> objects().read(document.id(), transaction.id())))
                .extracting(Problem::status, Problem::code)
                .containsExactly(409, "UPLOAD_IN_PROGRESS");

        // When : les deux envois sont finalisés
        uploads().complete(created.uploadId(), createdPart);
        var replacementPart = uploads().putPart(replacement.uploadId(), 1, new byte[] {7, 8, 9});
        uploads().complete(replacement.uploadId(), replacementPart);

        // Then : la transaction est validée, les deux contenus sont en place
        assertThat(transactions().commit(transaction.id()).status()).isEqualTo(TransactionStatus.COMMITTED);
        assertThat(objects().read(id)).containsExactly(4, 5);
        assertThat(objects().read(document.id())).containsExactly(7, 8, 9);
    }

    @Test
    default void should_abort_open_uploads_when_the_transaction_ends() {
        var bucket = newBucket();
        var transaction = transactions().open(Duration.ofMinutes(5));

        // Given : un envoi dans une transaction annulée ensuite, un autre dans une transaction implicite de 3 s
        var expiring = uploads().start(bucket, null, "PT3S", NO_DETAILS);
        uploads().putPart(expiring.uploadId(), 1, new byte[] {1});
        var expiringParts = storage().partBlobsOf(expiring.uploadId());
        var rolledBack = uploads().start(bucket, transaction.id(), null, NO_DETAILS);
        uploads().putPart(rolledBack.uploadId(), 1, new byte[] {2});
        var rolledBackParts = storage().partBlobsOf(rolledBack.uploadId());

        // When : la première transaction est annulée
        transactions().rollback(transaction.id());

        // Then : son envoi est abandonné, ses parties purgées, son objet supprimé
        assertThat(uploads().get(rolledBack.uploadId()).status()).isEqualTo(UploadStatus.ABORTED);
        assertThat(problemOf(() -> objects().metadata(rolledBack.objectId())).code())
                .isEqualTo("OBJECT_NOT_FOUND");
        await().atMost(TIMEOUT).until(() -> rolledBackParts.stream()
                .noneMatch(blob -> storage().exists(blob)));

        // And : l'envoi de la transaction expirée est abandonné de même
        await().atMost(TIMEOUT)
                .untilAsserted(() ->
                        assertThat(uploads().get(expiring.uploadId()).status()).isEqualTo(UploadStatus.ABORTED));
        assertThat(transactions().get(expiring.transactionId()).status()).isEqualTo(TransactionStatus.EXPIRED);
        await().atMost(TIMEOUT)
                .until(() -> expiringParts.stream().noneMatch(blob -> storage().exists(blob)));

        // And : ni l'un ni l'autre n'accepte de partie
        for (var upload : List.of(rolledBack, expiring)) {
            assertThat(problemOf(() -> uploads().putPart(upload.uploadId(), 2, new byte[] {3})))
                    .extracting(Problem::status, Problem::code)
                    .containsExactly(409, "UPLOAD_CLOSED");
        }
    }

    private static byte[] slice(byte[] content, int from, int to) {
        return Arrays.copyOfRange(content, from, to);
    }

    private static PartResponse result(Future<PartResponse> sent) {
        try {
            return sent.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }
}
