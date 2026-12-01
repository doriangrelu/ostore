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
package io.github.doriangrelu.ostore.application.result;

import io.github.doriangrelu.ostore.domain.model.Transaction;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Page de transactions, par ordre d'ouverture, chacune avec son statut réel.
 *
 * @param transactions transactions de la page
 * @param resumeAfter position de reprise de la page suivante, vide sur la dernière page
 */
public record TransactionPage(List<TransactionState> transactions, Optional<UUID> resumeAfter) {

    public TransactionPage {
        transactions = List.copyOf(transactions);
    }

    /**
     * Page construite à partir d'un élément de plus que la taille demandée (indique s'il en reste), le statut réel de
     * chaque transaction étant évalué à {@code asOf}.
     */
    public static TransactionPage of(List<Transaction> found, int pageSize, Instant asOf) {
        var page = found.size() <= pageSize ? found : found.subList(0, pageSize);
        var states = page.stream()
                .map(transaction -> new TransactionState(transaction, transaction.statusAt(asOf)))
                .toList();
        var resumeAfter = found.size() <= pageSize
                ? Optional.<UUID>empty()
                : Optional.of(page.getLast().id());
        return new TransactionPage(states, resumeAfter);
    }
}
