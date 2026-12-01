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
package io.github.doriangrelu.ostore.infrastructure.persistence.adapter;

import io.github.doriangrelu.ostore.application.port.out.TransactionRepository;
import io.github.doriangrelu.ostore.domain.model.Transaction;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus;
import io.github.doriangrelu.ostore.infrastructure.persistence.entity.TransactionEntity;
import io.github.doriangrelu.ostore.infrastructure.persistence.projection.TransactionIdRow;
import io.github.doriangrelu.ostore.infrastructure.persistence.repository.TransactionEntityRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jdbc.core.JdbcAggregateOperations;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Repository;

/** Adaptateur du port {@link TransactionRepository} sur Spring Data JDBC. */
@Repository
public class JdbcTransactionRepository implements TransactionRepository {

    private static final String OPEN = TransactionStatus.OPEN.name();

    private final TransactionEntityRepository entities;
    private final JdbcAggregateOperations aggregates;

    public JdbcTransactionRepository(TransactionEntityRepository entities, JdbcAggregateOperations aggregates) {
        this.entities = entities;
        this.aggregates = aggregates;
    }

    @Override
    public Transaction insert(Transaction transaction) {
        return entities.save(TransactionEntity.newRow(transaction)).toDomain();
    }

    @Override
    public Optional<Transaction> find(UUID id) {
        return entities.findById(id).map(TransactionEntity::toDomain);
    }

    /**
     * Requête par critères de Spring Data : les filtres absents n'apparaissent pas dans le SQL (Oracle confond une
     * chaîne vide avec {@code NULL}), et identifiants et dates y sont convertis selon le SGBD.
     */
    @Override
    public List<Transaction> list(
            @Nullable TransactionStatus status,
            @Nullable String reference,
            @Nullable Instant expiresBefore,
            Instant now,
            Optional<UUID> after,
            int limit) {
        var criteria = Criteria.empty();
        if (status != null) {
            criteria = criteria.and(statusAt(status, now));
        }
        if (reference != null) {
            criteria = criteria.and("clientReference").is(reference);
        }
        if (expiresBefore != null) {
            criteria = criteria.and("expiresAt").lessThan(expiresBefore);
        }
        if (after.isPresent()) {
            criteria = criteria.and("id").greaterThan(after.get());
        }
        var query = Query.query(criteria).sort(Sort.by("id")).limit(limit);
        return aggregates.findAll(query, TransactionEntity.class).stream()
                .map(TransactionEntity::toDomain)
                .toList();
    }

    /** Statut réel : une transaction ouverte dont l'échéance est passée est expirée (ADR-0016). */
    private static Criteria statusAt(TransactionStatus status, Instant now) {
        return switch (status) {
            case OPEN -> Criteria.where("status").is(OPEN).and("expiresAt").greaterThan(now);
            case EXPIRED ->
                Criteria.where("status")
                        .is(TransactionStatus.EXPIRED.name())
                        .or(Criteria.where("status").is(OPEN).and("expiresAt").lessThanOrEquals(now));
            case COMMITTED, ROLLED_BACK -> Criteria.where("status").is(status.name());
        };
    }

    @Override
    public Optional<Transaction> lock(UUID id) {
        return entities.findLockedById(id).map(TransactionEntity::toDomain);
    }

    @Override
    public Optional<Transaction> tryLockOpen(UUID id) {
        return entities.tryLockOpen(id).map(TransactionEntity::toDomain);
    }

    @Override
    public List<UUID> findDue(Instant now, int limit) {
        return entities.findDue(now, limit).stream().map(TransactionIdRow::id).toList();
    }

    @Override
    public Transaction update(Transaction transaction) {
        var current = entities.findById(transaction.id()).orElseThrow();
        return entities.save(current.updatedWith(transaction)).toDomain();
    }
}
