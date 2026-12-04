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

import io.github.doriangrelu.ostore.application.command.OpenTransactionCommand;
import io.github.doriangrelu.ostore.application.port.in.ObjectUseCases;
import io.github.doriangrelu.ostore.application.port.in.TransactionUseCases;
import io.github.doriangrelu.ostore.application.port.out.CurrentActor;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.OpenUploads;
import io.github.doriangrelu.ostore.application.port.out.TransactionRepository;
import io.github.doriangrelu.ostore.application.port.out.UnitOfWork;
import io.github.doriangrelu.ostore.application.result.ObjectPage;
import io.github.doriangrelu.ostore.application.result.TransactionDetails;
import io.github.doriangrelu.ostore.application.result.TransactionPage;
import io.github.doriangrelu.ostore.domain.exception.TransactionNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.UploadInProgressException;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.Transaction;
import io.github.doriangrelu.ostore.domain.model.vo.Actor;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionPolicy;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Implémentation des cas d'usage des transactions (ADR-0016).
 *
 * <p>Commit, rollback, prolongation et expiration verrouillent la ligne de la transaction dans une
 * {@link UnitOfWork} : ils s'excluent mutuellement et excluent toute écriture qui voudrait la rejoindre. Le
 * changement de statut et ses effets sur les objets sont validés ensemble, ou pas du tout.
 *
 * <p>Envois en plusieurs parties (ADR-0010) : une transaction dont un envoi est encore ouvert ne peut être validée,
 * l'objet visé n'ayant pas encore de contenu ; son annulation ou son expiration abandonne ses envois ouverts, dans la
 * même unité de travail que la suppression des écritures en attente.
 */
public final class TransactionService implements TransactionUseCases {

    private final TransactionRepository transactions;
    private final ObjectRepository objects;
    private final OpenUploads openUploads;
    private final UnitOfWork unitOfWork;
    private final TransactionPolicy policy;
    private final Clock clock;
    private final CurrentActor actor;

    public TransactionService(
            TransactionRepository transactions,
            ObjectRepository objects,
            OpenUploads openUploads,
            UnitOfWork unitOfWork,
            TransactionPolicy policy,
            Clock clock,
            CurrentActor actor) {
        this.transactions = transactions;
        this.objects = objects;
        this.openUploads = openUploads;
        this.unitOfWork = unitOfWork;
        this.policy = policy;
        this.clock = clock;
        this.actor = actor;
    }

    @Override
    public TransactionDetails open(OpenTransactionCommand command) {
        var now = clock.instant();
        var transaction = transactions.insert(
                Transaction.open(command.reference(), policy.resolve(command.ttl()), now, caller()));
        return details(transaction);
    }

    @Override
    public TransactionDetails get(UUID id) {
        return details(find(id));
    }

    @Override
    public ObjectPage listObjects(UUID id, Optional<UUID> after, int limit) {
        find(id);
        int pageSize = Math.clamp(limit, 1, ObjectUseCases.MAX_PAGE_SIZE);
        return ObjectPage.of(objects.listByTransaction(id, after, pageSize + 1), pageSize);
    }

    @Override
    public TransactionDetails commit(UUID id) {
        return unitOfWork.execute(() -> {
            var current = lock(id);
            var committed = current.commit(clock.instant(), caller());
            if (committed != current) {
                if (openUploads.existsInTransaction(id)) {
                    throw UploadInProgressException.inTransaction();
                }
                commitReplacements(id);
                objects.activatePending(id);
                return details(transactions.update(committed));
            }
            return details(current);
        });
    }

    @Override
    public TransactionDetails rollback(UUID id) {
        return unitOfWork.execute(() -> {
            var current = lock(id);
            return close(current, current.rollback(clock.instant(), caller()));
        });
    }

    @Override
    public TransactionDetails extend(UUID id, Duration ttl) {
        return unitOfWork.execute(
                () -> details(transactions.update(lock(id).extend(ttl, clock.instant(), policy, caller()))));
    }

    @Override
    public TransactionPage list(
            @Nullable TransactionStatus status,
            @Nullable String reference,
            @Nullable Instant expiresBefore,
            Optional<UUID> after,
            int limit) {
        // À la microseconde, comme les dates enregistrées : filtre et statut affiché s'accordent à la frontière.
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        int pageSize = Math.clamp(limit, 1, ObjectUseCases.MAX_PAGE_SIZE);
        // Un élément de plus que la page : sa présence indique qu'il reste des transactions.
        var found = transactions.list(status, reference, expiresBefore, now, after, pageSize + 1);
        return TransactionPage.of(found, pageSize, now);
    }

    @Override
    public List<UUID> findDue(int limit) {
        return transactions.findDue(clock.instant(), limit);
    }

    @Override
    public boolean expire(UUID id) {
        var now = clock.instant();
        // Verrou sans attente : une autre instance traite peut-être déjà cette transaction.
        return unitOfWork.execute(() -> transactions
                .tryLockOpen(id)
                .filter(transaction -> transaction.statusAt(now) == TransactionStatus.EXPIRED)
                .map(transaction -> close(transaction, transaction.expire(now)))
                .isPresent());
    }

    /**
     * Commit des remplacements en attente : chaque objet visé, verrouillé, prend sa version en attente selon la règle
     * du domaine ; les écritures sont faites en lots.
     */
    private void commitReplacements(UUID id) {
        var replacements = objects.findPendingReplacements(id);
        if (replacements.isEmpty()) {
            return;
        }
        var targets = objects.lockReplacementTargets(id);
        var committed = replacements.stream()
                .map(replacement -> targetOf(targets, replacement).withCommittedReplacement(replacement))
                .toList();
        objects.commitReplacements(id, committed);
    }

    private static StoredObject targetOf(Map<UUID, StoredObject> targets, StoredObject replacement) {
        var target = targets.get(replacement.publicId());
        if (target == null) {
            throw new IllegalStateException("target of pending replacement %s not found".formatted(replacement.id()));
        }
        return target;
    }

    /**
     * Clôture (annulation ou expiration) : abandonne les envois ouverts et supprime les écritures en attente si le
     * statut change. Les règles du
     * domaine renvoient la même instance quand l'opération est sans effet (idempotence).
     */
    private TransactionDetails close(Transaction current, Transaction closed) {
        if (closed == current) {
            return details(current);
        }
        openUploads.abortAll(current.id());
        objects.deletePending(current.id());
        return details(transactions.update(closed));
    }

    /** Appelant à tracer (ADR-0008 §5) ; aucun sécurité coupée. */
    private @Nullable Actor caller() {
        return actor.get().orElse(null);
    }

    private Transaction find(UUID id) {
        return transactions.find(id).orElseThrow(() -> new TransactionNotFoundException(id));
    }

    private Transaction lock(UUID id) {
        return transactions.lock(id).orElseThrow(() -> new TransactionNotFoundException(id));
    }

    private TransactionDetails details(Transaction transaction) {
        return new TransactionDetails(
                transaction, transaction.statusAt(clock.instant()), objects.countByTransaction(transaction.id()));
    }
}
