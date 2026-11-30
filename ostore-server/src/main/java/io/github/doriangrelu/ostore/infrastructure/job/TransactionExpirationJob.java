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
package io.github.doriangrelu.ostore.infrastructure.job;

import io.github.doriangrelu.ostore.application.port.in.TransactionUseCases;
import io.github.doriangrelu.ostore.infrastructure.properties.TransactionProperties;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Expire les transactions échues (ADR-0016) : leurs écritures en attente sont supprimées et leurs blobs purgés.
 * Sûr en cluster : chaque transaction est verrouillée sans attente par l'instance qui la traite.
 */
@Component
public class TransactionExpirationJob {

    private static final Logger LOG = LoggerFactory.getLogger(TransactionExpirationJob.class);

    private final TransactionUseCases transactions;
    private final TransactionProperties properties;

    public TransactionExpirationJob(TransactionUseCases transactions, TransactionProperties properties) {
        this.transactions = transactions;
        this.properties = properties;
    }

    /**
     * Traite les lots de transactions échues jusqu'à épuisement. Chaque transaction est expirée à part : un échec
     * est tracé et n'empêche pas l'expiration des suivantes ; la transaction en échec n'est pas retentée dans le même
     * passage, mais au suivant.
     *
     * <p>Limite : si un lot entier ({@code expiration-batch-size}) échoue durablement, les lots suivants attendent
     * qu'il soit réparé ; chaque passage le signale par un avertissement par transaction.
     */
    @Scheduled(
            fixedDelayString = "${ostore.transactions.expiration-interval:PT30S}",
            initialDelayString = "${ostore.transactions.expiration-interval:PT30S}")
    public void expireDueTransactions() {
        int batchSize = properties.expirationBatchSize();
        var failed = new HashSet<UUID>();
        List<UUID> due;
        int expired;
        do {
            due = transactions.findDue(batchSize);
            expired = (int) due.stream()
                    .filter(id -> !failed.contains(id))
                    .filter(id -> expire(id, failed))
                    .count();
            if (expired > 0) {
                LOG.info("{} transaction(s) expired", expired);
            }
            // Un lot plein mais sans aucune expiration (échecs ou autres instances) : on s'arrête jusqu'au passage
            // suivant.
        } while (due.size() == batchSize && expired > 0);
    }

    private boolean expire(UUID id, Set<UUID> failed) {
        try {
            return transactions.expire(id);
        } catch (RuntimeException e) {
            LOG.warn("Unable to expire transaction {}, retried at the next run", id, e);
            failed.add(id);
            return false;
        }
    }
}
