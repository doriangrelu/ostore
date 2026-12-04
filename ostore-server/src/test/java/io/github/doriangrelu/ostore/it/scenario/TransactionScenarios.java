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
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.doriangrelu.ostore.contract.dto.CopyObjectRequest;
import io.github.doriangrelu.ostore.contract.dto.ExtendTransactionRequest;
import io.github.doriangrelu.ostore.contract.dto.ObjectStatus;
import io.github.doriangrelu.ostore.contract.dto.ObjectSummaryResponse;
import io.github.doriangrelu.ostore.contract.dto.OpenTransactionRequest;
import io.github.doriangrelu.ostore.contract.dto.TransactionStatus;
import io.github.doriangrelu.ostore.contract.dto.TransactionSummaryResponse;
import io.github.doriangrelu.ostore.it.support.FixedActor;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.InputStreamResource;

/** Scénarios « transactions » de bout en bout (ADR-0016). */
public interface TransactionScenarios extends IntegrationScenario {

    byte[] V1 = "version 1".getBytes(UTF_8);
    byte[] V2 = "version 2".getBytes(UTF_8);
    byte[] V3 = "version 3".getBytes(UTF_8);
    Duration TIMEOUT = Duration.ofSeconds(15);

    @Test
    default void should_commit_the_objects_written_in_a_transaction() {
        var invoices = newBucket();
        var archive = newBucket();

        // Given : une transaction et deux dépôts, dans deux buckets
        var transaction = transactions().open(new OpenTransactionRequest(Duration.ofMinutes(5), "case-42"));
        assertThat(transaction.status()).isEqualTo(TransactionStatus.OPEN);
        assertThat(transaction.reference()).isEqualTo("case-42");
        var invoice = objects().createIn(transaction.id(), invoices, "invoice.pdf", V1);
        var copy = objects().createIn(transaction.id(), archive, "invoice-copy.pdf", V1);
        var discarded = objects().createIn(transaction.id(), invoices, "draft.pdf", V2);

        // Then : en attente, absents des listes mais lisibles par identifiant
        assertThat(invoice.status()).isEqualTo(ObjectStatus.PENDING);
        assertThat(invoice.transactionId()).isEqualTo(transaction.id());
        assertThat(objects().list(invoices, null, 1000, null).objects()).isEmpty();
        assertThat(objects().read(invoice.id())).isEqualTo(V1);

        // And : un objet en attente peut être retiré de sa transaction
        objects().delete(discarded.id(), transaction.id());
        assertThat(transactions().get(transaction.id()).objectCount()).isEqualTo(2);
        assertThat(transactions().objects(transaction.id(), 1000, null).objects())
                .extracting(ObjectSummaryResponse::id)
                .containsExactly(invoice.id(), copy.id());
        assertThat(problemOf(() -> transactions().objects(transaction.id(), 10, "not-a-token")))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "INVALID_CONTINUATION_TOKEN");

        // When : la transaction est validée
        var committed = transactions().commit(transaction.id());

        // Then : les objets sont actifs et listés ; valider à nouveau est sans effet
        assertThat(committed.status()).isEqualTo(TransactionStatus.COMMITTED);
        assertThat(committed.closedAt()).isNotNull();
        assertThat(objects().metadata(invoice.id()).status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(objects().list(archive, null, 1000, null).objects())
                .extracting(ObjectSummaryResponse::id)
                .containsExactly(copy.id());
        assertThat(transactions().commit(transaction.id()).status()).isEqualTo(TransactionStatus.COMMITTED);

        // And : une transaction validée n'accepte plus ni annulation ni écriture
        assertThat(problemOf(() -> transactions().rollback(transaction.id())))
                .extracting(Problem::code, Problem::transactionStatus)
                .containsExactly("TRANSACTION_CLOSED", "COMMITTED");
        assertThat(problemOf(() -> objects().createIn(transaction.id(), invoices, "late.pdf", V1))
                        .code())
                .isEqualTo("TRANSACTION_CLOSED");
    }

    @Test
    default void should_discard_pending_writes_on_rollback() {
        var bucket = newBucket();
        var transaction = transactions().open(Duration.ofMinutes(5));
        var pending = objects().createIn(transaction.id(), bucket, "tmp.bin", V1);
        var blob = storage().blobOf(pending.id());

        // Then : un bucket contenant un objet en attente n'est pas vide
        assertThat(problemOf(() -> rest().delete(bucket)).code()).isEqualTo("BUCKET_NOT_EMPTY");

        // When : la transaction est annulée
        var rolledBack = transactions().rollback(transaction.id());

        // Then : l'objet a disparu, son blob est purgé ; annuler à nouveau est sans effet, valider est refusé
        assertThat(rolledBack.status()).isEqualTo(TransactionStatus.ROLLED_BACK);
        assertThat(problemOf(() -> objects().metadata(pending.id())).code()).isEqualTo("OBJECT_NOT_FOUND");
        await().atMost(TIMEOUT).until(() -> !storage().exists(blob));
        assertThat(transactions().rollback(transaction.id()).status()).isEqualTo(TransactionStatus.ROLLED_BACK);
        assertThat(problemOf(() -> transactions().commit(transaction.id())))
                .extracting(Problem::status, Problem::transactionStatus)
                .containsExactly(409, "ROLLED_BACK");
        rest().delete(bucket);
    }

    @Test
    default void should_expire_an_implicit_transaction_and_delete_its_object() {
        var bucket = newBucket();

        // Given : un dépôt qui crée sa propre transaction, d'une seconde
        var pending = objects().createPending(bucket, "upload.tmp", V1, "PT1S");
        assertThat(pending.status()).isEqualTo(ObjectStatus.PENDING);
        var transactionId = pending.transactionId();
        assertThat(transactionId).isNotNull();
        var blob = storage().blobOf(pending.id());

        // Then : sans validation, la transaction expire, l'objet et son blob disparaissent
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(
                        problemOf(() -> objects().metadata(pending.id())).code())
                .isEqualTo("OBJECT_NOT_FOUND"));
        await().atMost(TIMEOUT).until(() -> !storage().exists(blob));
        assertThat(transactions().get(transactionId).status()).isEqualTo(TransactionStatus.EXPIRED);
        assertThat(problemOf(() -> transactions().commit(transactionId)).transactionStatus())
                .isEqualTo("EXPIRED");
    }

    @Test
    default void should_stage_the_replacement_of_an_active_object_until_commit() {
        var bucket = newBucket();
        var document = objects().create(bucket, "contract.pdf", "application/pdf", V1);
        var originalBlob = storage().blobOf(document.id());
        var transaction = transactions().open(Duration.ofMinutes(5));

        // When : le contenu est remplacé dans la transaction
        var staged = objects().replaceIn(transaction.id(), document.id(), V2);

        // Then : même identifiant, version en attente lisible avec la transaction, version validée inchangée
        assertThat(staged.id()).isEqualTo(document.id());
        assertThat(staged.status()).isEqualTo(ObjectStatus.PENDING);
        assertThat(objects().read(document.id(), transaction.id())).isEqualTo(V2);
        assertThat(objects().read(document.id())).isEqualTo(V1);
        assertThat(objects().metadata(document.id()).status()).isEqualTo(ObjectStatus.ACTIVE);

        // And : l'objet est verrouillé pour toute autre écriture, sans que l'erreur révèle la transaction
        var locked = problemOf(() -> objects().replace(document.id(), "text/plain", V3));
        assertThat(locked.code()).isEqualTo("OBJECT_LOCKED");
        assertThat(locked.detail())
                .contains(document.id().toString())
                .doesNotContain(transaction.id().toString());
        assertThat(problemOf(() -> objects().delete(document.id())).code()).isEqualTo("OBJECT_LOCKED");
        var other = transactions().open(Duration.ofMinutes(5));
        assertThat(problemOf(() -> objects().replaceIn(other.id(), document.id(), V3))
                        .code())
                .isEqualTo("OBJECT_LOCKED");

        // And : la même transaction peut corriger sa version en attente
        objects().replaceIn(transaction.id(), document.id(), V3);
        assertThat(objects().read(document.id(), transaction.id())).isEqualTo(V3);
        assertThat(transactions().objects(transaction.id(), 1000, null).objects())
                .extracting(ObjectSummaryResponse::id)
                .containsExactly(document.id());

        // When : la transaction est validée
        transactions().commit(transaction.id());

        // Then : le nouveau contenu est actif sous le même identifiant, l'ancien blob est purgé
        var committed = objects().metadata(document.id());
        assertThat(committed.status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(committed.createdAt()).isEqualTo(document.createdAt());
        assertThat(objects().read(document.id())).isEqualTo(V3);
        await().atMost(TIMEOUT).until(() -> !storage().exists(originalBlob));
        objects().replace(document.id(), "text/plain", V1);
        transactions().rollback(other.id());
    }

    @Test
    default void should_reserve_a_pending_object_to_its_transaction() {
        var bucket = newBucket();
        var transaction = transactions().open(Duration.ofMinutes(5));
        var other = transactions().open(Duration.ofMinutes(5));
        var scan = objects().createIn(transaction.id(), bucket, "scan.pdf", V1);
        var sameBucket = new CopyObjectRequest(null, null);

        // Then : hors de sa transaction, l'objet en attente ne se remplace, ne se supprime ni ne se copie
        assertThat(List.<Runnable>of(
                        () -> objects().replace(scan.id(), "text/plain", V2),
                        () -> objects().replaceIn(other.id(), scan.id(), V2),
                        () -> objects().replacePending(scan.id(), V2, "PT5M"),
                        () -> objects().delete(scan.id()),
                        () -> objects().delete(scan.id(), other.id()),
                        () -> objects().copy(scan.id(), sameBucket),
                        () -> objects().copyIn(other.id(), scan.id(), sameBucket),
                        () -> objects().copy(scan.id(), null, "PT5M", sameBucket)))
                .allSatisfy(write -> assertThat(problemOf(write::run).code()).isEqualTo("OBJECT_LOCKED"));
        assertThat(objects().read(scan.id())).isEqualTo(V1);

        // When : la transaction corrige l'objet, puis le copie
        objects().replaceIn(transaction.id(), scan.id(), V2);
        var copy = objects().copyIn(transaction.id(), scan.id(), sameBucket);

        // Then : la copie est en attente dans la même transaction, avec le contenu corrigé
        assertThat(copy.status()).isEqualTo(ObjectStatus.PENDING);
        assertThat(copy.transactionId()).isEqualTo(transaction.id());
        assertThat(objects().read(copy.id())).isEqualTo(V2);

        // When : la transaction est annulée
        transactions().rollback(transaction.id());

        // Then : l'objet et sa copie disparaissent ensemble
        assertThat(problemOf(() -> objects().metadata(scan.id())).code()).isEqualTo("OBJECT_NOT_FOUND");
        assertThat(problemOf(() -> objects().metadata(copy.id())).code()).isEqualTo("OBJECT_NOT_FOUND");
        transactions().rollback(other.id());
    }

    @Test
    default void should_copy_the_pending_version_within_its_transaction() {
        var bucket = newBucket();
        var document = objects().create(bucket, "contract.pdf", "application/pdf", V1);
        var transaction = transactions().open(Duration.ofMinutes(5));
        objects().replaceIn(transaction.id(), document.id(), V2);
        var sameBucket = new CopyObjectRequest(null, null);

        // When : l'objet est copié hors transaction, puis dans la transaction du remplacement
        var committedCopy = objects().copy(document.id(), sameBucket);
        var stagedCopy = objects().copyIn(transaction.id(), document.id(), sameBucket);

        // Then : hors transaction, la version validée ; dans la transaction, la version en attente
        assertThat(committedCopy.status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(objects().read(committedCopy.id())).isEqualTo(V1);
        assertThat(stagedCopy.status()).isEqualTo(ObjectStatus.PENDING);
        assertThat(objects().read(stagedCopy.id())).isEqualTo(V2);

        // When : la transaction est validée
        transactions().commit(transaction.id());

        // Then : l'objet et sa copie portent la nouvelle version
        assertThat(objects().read(document.id())).isEqualTo(V2);
        assertThat(objects().metadata(stagedCopy.id()).status()).isEqualTo(ObjectStatus.ACTIVE);
    }

    @Test
    default void should_commit_several_staged_replacements_with_their_names_and_metadata() {
        var bucket = newBucket();
        var first = objects().create(bucket, "first.txt", "text/plain", V1, "version=1", "owner=alice");
        var second = objects().create(bucket, "second.txt", "text/plain", V1, "version=1");
        var firstBlob = storage().blobOf(first.id());
        var secondBlob = storage().blobOf(second.id());
        var transaction = transactions().open(Duration.ofMinutes(5));

        // When : deux remplacements, l'un renommé, chacun avec ses métadonnées, sont validés ensemble
        objects().replaceIn(transaction.id(), first.id(), "first-v2.txt", V2, "version=2");
        objects().replaceIn(transaction.id(), second.id(), null, V3, "version=2", "reviewed=yes");
        transactions().commit(transaction.id());

        // Then : chaque objet porte sa nouvelle version, son nom et ses métadonnées, sous le même identifiant
        var committedFirst = objects().metadata(first.id());
        assertThat(committedFirst.status()).isEqualTo(ObjectStatus.ACTIVE);
        assertThat(committedFirst.name()).isEqualTo("first-v2.txt");
        assertThat(committedFirst.metadata()).isEqualTo(Map.of("version", "2"));
        assertThat(objects().read(first.id())).isEqualTo(V2);
        var committedSecond = objects().metadata(second.id());
        assertThat(committedSecond.name()).isEqualTo("second.txt");
        assertThat(committedSecond.metadata()).isEqualTo(Map.of("version", "2", "reviewed", "yes"));
        assertThat(objects().read(second.id())).isEqualTo(V3);

        // And : les anciens blobs sont purgés
        await().atMost(TIMEOUT)
                .until(() -> !storage().exists(firstBlob) && !storage().exists(secondBlob));
    }

    @Test
    default void should_list_transactions_filtered_by_status_reference_and_deadline_page_by_page() {
        // Given : trois transactions d'un même dossier (référence unique au test), l'une validée
        var reference = "case-" + UUID.randomUUID();
        var soon = transactions().open(new OpenTransactionRequest(Duration.ofMinutes(1), reference));
        var later = transactions().open(new OpenTransactionRequest(Duration.ofHours(1), reference));
        var committed = transactions().open(new OpenTransactionRequest(Duration.ofHours(1), reference));
        transactions().commit(committed.id());

        // Then : par référence, toutes, dans l'ordre d'ouverture
        assertThat(transactions().list(null, reference, null, 100, null).transactions())
                .extracting(TransactionSummaryResponse::id)
                .containsExactly(soon.id(), later.id(), committed.id());

        // And : par statut réel, puis par échéance proche
        assertThat(transactions()
                        .list(TransactionStatus.OPEN, reference, null, 100, null)
                        .transactions())
                .extracting(TransactionSummaryResponse::id)
                .containsExactly(soon.id(), later.id());
        assertThat(transactions()
                        .list(TransactionStatus.OPEN, reference, Instant.now().plus(Duration.ofMinutes(5)), 100, null)
                        .transactions())
                .extracting(TransactionSummaryResponse::id)
                .containsExactly(soon.id());

        // And : page par page, avec le jeton de continuation
        var first = transactions().list(null, reference, null, 2, null);
        assertThat(first.transactions())
                .extracting(TransactionSummaryResponse::id)
                .containsExactly(soon.id(), later.id());
        assertThat(first.nextContinuationToken()).isNotNull();
        var second = transactions().list(null, reference, null, 2, first.nextContinuationToken());
        assertThat(second.transactions())
                .extracting(TransactionSummaryResponse::id)
                .containsExactly(committed.id());
        assertThat(second.nextContinuationToken()).isNull();

        // And : une transaction échue est expirée, même avant le passage du job ; une validée est validée
        var expiring = transactions().open(new OpenTransactionRequest(Duration.ofSeconds(1), reference));
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(transactions()
                        .list(TransactionStatus.EXPIRED, reference, null, 100, null)
                        .transactions())
                .extracting(TransactionSummaryResponse::id)
                .containsExactly(expiring.id()));
        assertThat(transactions()
                        .list(TransactionStatus.OPEN, reference, null, 100, null)
                        .transactions())
                .extracting(TransactionSummaryResponse::id)
                .doesNotContain(expiring.id());
        assertThat(transactions()
                        .list(TransactionStatus.COMMITTED, reference, null, 100, null)
                        .transactions())
                .extracting(TransactionSummaryResponse::id)
                .containsExactly(committed.id());

        // And : un jeton invalide est refusé
        assertThat(problemOf(() -> transactions().list(null, reference, null, 10, "not-a-token"))
                        .code())
                .isEqualTo("INVALID_CONTINUATION_TOKEN");
        transactions().rollback(soon.id());
        transactions().rollback(later.id());
    }

    @Test
    default void should_record_the_actors_of_a_transaction() {
        var actor = FixedActor.EXPECTED;
        var reference = "actors-" + UUID.randomUUID();

        // When : une transaction est ouverte, prolongée puis validée ; une autre est annulée
        var opened = transactions().open(new OpenTransactionRequest(Duration.ofMinutes(5), reference));
        var extended = transactions().extend(opened.id(), new ExtendTransactionRequest(Duration.ofMinutes(30)));
        var committed = transactions().commit(opened.id());
        var other = transactions().open(new OpenTransactionRequest(Duration.ofMinutes(5), reference));
        var rolledBack = transactions().rollback(other.id());

        // Then : chaque acteur est relu de la base
        assertThat(opened.openedBy()).isEqualTo(actor);
        assertThat(extended.lastExtendedBy()).isEqualTo(actor);
        assertThat(committed.closedBy()).isEqualTo(actor);
        assertThat(rolledBack.closedBy()).isEqualTo(actor);
        var reloaded = transactions().get(opened.id());
        assertThat(reloaded.openedBy()).isEqualTo(actor);
        assertThat(reloaded.lastExtendedBy()).isEqualTo(actor);
        assertThat(reloaded.closedBy()).isEqualTo(actor);

        // And : la liste montre qui a ouvert
        assertThat(transactions().list(null, reference, null, 10, null).transactions())
                .extracting(TransactionSummaryResponse::openedBy)
                .containsExactly(actor, actor);
    }

    @Test
    default void should_discard_a_staged_replacement_and_bound_transaction_lifetimes() {
        var bucket = newBucket();
        var document = objects().create(bucket, "contract.pdf", "application/pdf", V1);
        var transaction = transactions().open(Duration.ofMinutes(1));
        objects().replaceIn(transaction.id(), document.id(), V2);

        // When : la transaction est prolongée
        var extended = transactions().extend(transaction.id(), new ExtendTransactionRequest(Duration.ofMinutes(10)));

        // Then : l'échéance est repoussée, mais jamais au-delà de la durée maximale (24 h)
        assertThat(extended.expiresAt()).isAfter(transaction.expiresAt());
        assertThat(problemOf(() -> transactions()
                                .extend(transaction.id(), new ExtendTransactionRequest(Duration.ofDays(2))))
                        .code())
                .isEqualTo("INVALID_TTL");

        // When : la transaction est annulée
        transactions().rollback(transaction.id());

        // Then : l'objet garde sa version validée et redevient modifiable ; plus de prolongation possible
        assertThat(objects().read(document.id())).isEqualTo(V1);
        assertThat(objects().read(document.id(), transaction.id())).isEqualTo(V1);
        objects().replace(document.id(), "text/plain", V3);
        assertThat(problemOf(() -> transactions()
                                .extend(transaction.id(), new ExtendTransactionRequest(Duration.ofMinutes(1))))
                        .code())
                .isEqualTo("TRANSACTION_CLOSED");

        // And : les demandes invalides sont refusées avec un code métier
        assertThat(problemOf(() -> transactions().open(Duration.ofDays(2))).code())
                .isEqualTo("INVALID_TTL");
        assertThat(problemOf(() -> transactions().get(UUID.randomUUID())).code())
                .isEqualTo("TRANSACTION_NOT_FOUND");
        assertThat(problemOf(() -> objects().createPending(bucket, "x", V1, "tomorrow"))
                        .code())
                .isEqualTo("INVALID_TTL");
        assertThat(problemOf(() -> objects()
                                .create(
                                        bucket,
                                        "x",
                                        V1.length,
                                        "text/plain",
                                        List.of(),
                                        UUID.randomUUID(),
                                        "PT1M",
                                        new InputStreamResource(new ByteArrayInputStream(V1))))
                        .code())
                .isEqualTo("CONFLICTING_TRANSACTION_HEADERS");
    }
}
