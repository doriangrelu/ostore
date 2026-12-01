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
package io.github.doriangrelu.ostore.application.port.in;

import io.github.doriangrelu.ostore.application.command.OpenTransactionCommand;
import io.github.doriangrelu.ostore.application.result.ObjectPage;
import io.github.doriangrelu.ostore.application.result.TransactionDetails;
import io.github.doriangrelu.ostore.application.result.TransactionPage;
import io.github.doriangrelu.ostore.domain.exception.InvalidTtlException;
import io.github.doriangrelu.ostore.domain.exception.TransactionClosedException;
import io.github.doriangrelu.ostore.domain.exception.TransactionNotFoundException;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Cas d'usage des transactions (ADR-0016). Une transaction inconnue lève {@link TransactionNotFoundException}.
 */
public interface TransactionUseCases {

    /**
     * Ouvre une transaction.
     *
     * @throws InvalidTtlException si la durée demandée est invalide
     */
    TransactionDetails open(OpenTransactionCommand command);

    TransactionDetails get(UUID id);

    /** Objets de la transaction, paginés. */
    ObjectPage listObjects(UUID id, Optional<UUID> after, int limit);

    /**
     * Valide la transaction : ses écritures en attente deviennent effectives. Sans effet si elle l'est déjà.
     *
     * @throws TransactionClosedException si elle est annulée ou expirée
     */
    TransactionDetails commit(UUID id);

    /**
     * Annule la transaction : ses écritures en attente sont supprimées. Sans effet si elle est déjà annulée ou
     * expirée.
     *
     * @throws TransactionClosedException si elle est validée
     */
    TransactionDetails rollback(UUID id);

    /**
     * Repousse l'échéance à maintenant + {@code ttl}.
     *
     * @throws TransactionClosedException si elle n'est plus ouverte
     * @throws InvalidTtlException si la durée totale dépasserait le maximum
     */
    TransactionDetails extend(UUID id, Duration ttl);

    /**
     * Transactions par ordre d'ouverture, filtrées par les critères renseignés (ADR-0017 §5).
     *
     * @param status statut réel (une transaction échue est expirée), {@code null} = tous
     * @param reference référence client exacte, {@code null} = toutes
     * @param expiresBefore échéance strictement antérieure, {@code null} = toutes
     * @param after reprise après cette position (pagination)
     * @param limit taille de page, bornée à {@link ObjectUseCases#MAX_PAGE_SIZE}
     */
    TransactionPage list(
            @Nullable TransactionStatus status,
            @Nullable String reference,
            @Nullable Instant expiresBefore,
            Optional<UUID> after,
            int limit);

    /** Transactions ouvertes dont l'échéance est passée, les plus anciennes d'abord (job d'expiration). */
    List<UUID> findDue(int limit);

    /**
     * Expire une transaction échue : ses écritures en attente sont supprimées. Sans effet si une autre instance la
     * traite déjà ou si elle n'est plus ouverte.
     *
     * @return {@code true} si la transaction a été expirée par cet appel
     */
    boolean expire(UUID id);
}
