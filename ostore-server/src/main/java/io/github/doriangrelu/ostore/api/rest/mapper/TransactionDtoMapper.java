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
package io.github.doriangrelu.ostore.api.rest.mapper;

import io.github.doriangrelu.ostore.application.command.TransactionMode;
import io.github.doriangrelu.ostore.application.result.TransactionDetails;
import io.github.doriangrelu.ostore.application.result.TransactionPage;
import io.github.doriangrelu.ostore.contract.dto.ActorResponse;
import io.github.doriangrelu.ostore.contract.dto.TransactionListResponse;
import io.github.doriangrelu.ostore.contract.dto.TransactionResponse;
import io.github.doriangrelu.ostore.contract.dto.TransactionStatus;
import io.github.doriangrelu.ostore.contract.dto.TransactionSummaryResponse;
import io.github.doriangrelu.ostore.domain.exception.ConflictingTransactionOptionsException;
import io.github.doriangrelu.ostore.domain.exception.InvalidTtlException;
import io.github.doriangrelu.ostore.domain.model.vo.Actor;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Conversion entre transactions du domaine, DTO du contrat et en-têtes transactionnels. */
public final class TransactionDtoMapper {

    private TransactionDtoMapper() {}

    public static TransactionResponse toResponse(TransactionDetails details) {
        var transaction = details.transaction();
        return new TransactionResponse(
                transaction.id(),
                TransactionStatus.valueOf(details.status().name()),
                transaction.reference(),
                transaction.createdAt(),
                transaction.expiresAt(),
                transaction.closedAt(),
                details.objectCount(),
                toActorResponse(transaction.openedBy()),
                toActorResponse(transaction.closedBy()),
                toActorResponse(transaction.lastExtendedBy()));
    }

    /** Page de transactions, chacune avec son statut réel. */
    public static TransactionListResponse toListResponse(TransactionPage page) {
        var transactions = page.transactions().stream()
                .map(state -> new TransactionSummaryResponse(
                        state.transaction().id(),
                        TransactionStatus.valueOf(state.status().name()),
                        state.transaction().reference(),
                        state.transaction().createdAt(),
                        state.transaction().expiresAt(),
                        state.transaction().closedAt(),
                        toActorResponse(state.transaction().openedBy()),
                        toActorResponse(state.transaction().closedBy()),
                        toActorResponse(state.transaction().lastExtendedBy())))
                .toList();
        return new TransactionListResponse(
                transactions, page.resumeAfter().map(UUID::toString).orElse(null));
    }

    private static @Nullable ActorResponse toActorResponse(@Nullable Actor actor) {
        return actor == null ? null : new ActorResponse(actor.sub(), actor.name());
    }

    /** Statut du domaine correspondant au filtre reçu, {@code null} s'il est absent. */
    public static io.github.doriangrelu.ostore.domain.model.vo.@Nullable TransactionStatus toDomainStatus(
            @Nullable TransactionStatus status) {
        return status == null
                ? null
                : io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus.valueOf(status.name());
    }

    /** Référence filtrée : une valeur vide vaut absence (Oracle la confondrait avec {@code NULL}). */
    public static @Nullable String toReference(@Nullable String reference) {
        return reference == null || reference.isBlank() ? null : reference;
    }

    /**
     * Mode transactionnel d'une écriture à partir des en-têtes {@code X-OStore-Transaction-Id} et
     * {@code X-OStore-Pending-Ttl}.
     *
     * @throws ConflictingTransactionOptionsException si les deux en-têtes sont présents
     * @throws InvalidTtlException si la durée n'est pas au format ISO-8601
     */
    public static TransactionMode toTransactionMode(@Nullable UUID transactionId, @Nullable String pendingTtl) {
        if (transactionId != null && pendingTtl != null) {
            throw new ConflictingTransactionOptionsException();
        }
        return TransactionMode.of(transactionId, pendingTtl == null ? null : parseTtl(pendingTtl));
    }

    private static Duration parseTtl(String value) {
        try {
            return Duration.parse(value);
        } catch (DateTimeParseException e) {
            throw new InvalidTtlException("'%s' is not an ISO-8601 duration".formatted(value));
        }
    }
}
