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
package io.github.doriangrelu.ostore.domain.model;

import static io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus.COMMITTED;
import static io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus.EXPIRED;
import static io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus.OPEN;
import static io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus.ROLLED_BACK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.doriangrelu.ostore.domain.exception.InvalidTtlException;
import io.github.doriangrelu.ostore.domain.exception.TransactionClosedException;
import io.github.doriangrelu.ostore.domain.model.vo.Actor;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionPolicy;
import io.github.doriangrelu.ostore.domain.model.vo.TransactionStatus;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Machine à états des transactions : règle pure et combinatoire (ADR-0011). */
class TransactionTest {

    private static final Instant OPENED = Instant.parse("2026-09-30T10:00:00Z");
    private static final Instant BEFORE_EXPIRY = OPENED.plusSeconds(60);
    private static final Instant AFTER_EXPIRY = OPENED.plusSeconds(3600);
    private static final TransactionPolicy POLICY = new TransactionPolicy(Duration.ofMinutes(15), Duration.ofDays(1));
    private static final Actor WRITER = new Actor("sub-writer", "writer");
    private static final Actor ADMIN = new Actor("sub-admin", "admin");

    @Test
    void should_be_expired_once_due_even_if_not_yet_processed() {
        var open = open();

        assertThat(open.statusAt(BEFORE_EXPIRY)).isEqualTo(OPEN);
        assertThat(open.statusAt(OPENED.plus(Duration.ofMinutes(15)))).isEqualTo(EXPIRED);
    }

    @Test
    void should_commit_an_open_transaction_idempotently() {
        var committed = open().commit(BEFORE_EXPIRY, WRITER);

        assertThat(committed.status()).isEqualTo(COMMITTED);
        assertThat(committed.closedAt()).isEqualTo(BEFORE_EXPIRY);
        assertThat(committed.commit(AFTER_EXPIRY, WRITER)).isSameAs(committed);
    }

    @Test
    void should_roll_back_an_open_or_already_closed_without_commit_transaction_idempotently() {
        var rolledBack = open().rollback(BEFORE_EXPIRY, WRITER);

        assertThat(rolledBack.status()).isEqualTo(ROLLED_BACK);
        assertThat(rolledBack.rollback(AFTER_EXPIRY, WRITER)).isSameAs(rolledBack);
        assertThat(open().rollback(AFTER_EXPIRY, WRITER).status()).isEqualTo(EXPIRED);
    }

    @ParameterizedTest
    @EnumSource(names = {"ROLLED_BACK", "EXPIRED"})
    void should_refuse_to_commit_a_transaction_closed_without_commit(TransactionStatus closedStatus) {
        var closed = closedStatus == ROLLED_BACK ? open().rollback(BEFORE_EXPIRY, WRITER) : open();
        var when = closedStatus == ROLLED_BACK ? BEFORE_EXPIRY : AFTER_EXPIRY;

        assertThatThrownBy(() -> closed.commit(when, WRITER))
                .isInstanceOfSatisfying(TransactionClosedException.class, e -> assertThat(e.status())
                        .isEqualTo(closedStatus));
    }

    /** Garde d'une écriture qui rejoint la transaction, dont l'enregistrement d'un envoi en plusieurs parties. */
    @Test
    void should_accept_a_write_only_while_open() {
        open().ensureOpen(BEFORE_EXPIRY);

        assertThatThrownBy(() -> open().ensureOpen(AFTER_EXPIRY))
                .isInstanceOfSatisfying(TransactionClosedException.class, e -> assertThat(e.status())
                        .isEqualTo(EXPIRED));
        assertThatThrownBy(() -> open().commit(BEFORE_EXPIRY, WRITER).ensureOpen(BEFORE_EXPIRY))
                .isInstanceOfSatisfying(TransactionClosedException.class, e -> assertThat(e.status())
                        .isEqualTo(COMMITTED));
        assertThatThrownBy(() -> open().rollback(BEFORE_EXPIRY, WRITER).ensureOpen(BEFORE_EXPIRY))
                .isInstanceOfSatisfying(TransactionClosedException.class, e -> assertThat(e.status())
                        .isEqualTo(ROLLED_BACK));
    }

    @Test
    void should_refuse_to_roll_back_or_extend_a_committed_transaction() {
        var committed = open().commit(BEFORE_EXPIRY, WRITER);

        assertThatThrownBy(() -> committed.rollback(BEFORE_EXPIRY, WRITER))
                .isInstanceOf(TransactionClosedException.class);
        assertThatThrownBy(() -> committed.extend(Duration.ofMinutes(5), BEFORE_EXPIRY, POLICY, WRITER))
                .isInstanceOf(TransactionClosedException.class);
    }

    @Test
    void should_extend_within_the_maximum_lifetime_only() {
        var extended = open().extend(Duration.ofHours(2), BEFORE_EXPIRY, POLICY, WRITER);

        assertThat(extended.expiresAt()).isEqualTo(BEFORE_EXPIRY.plus(Duration.ofHours(2)));
        assertThatThrownBy(
                        () -> extended.extend(Duration.ofHours(23), OPENED.plus(Duration.ofHours(2)), POLICY, WRITER))
                .isInstanceOf(InvalidTtlException.class);
    }

    @Test
    void should_record_who_opens_extends_and_commits() {
        var opened = open();
        var extended = opened.extend(Duration.ofMinutes(30), BEFORE_EXPIRY, POLICY, ADMIN);
        var committed = extended.commit(BEFORE_EXPIRY, WRITER);

        assertThat(opened.openedBy()).isEqualTo(WRITER);
        assertThat(opened.closedBy()).isNull();
        assertThat(opened.lastExtendedBy()).isNull();
        assertThat(committed.openedBy()).isEqualTo(WRITER);
        assertThat(committed.lastExtendedBy()).isEqualTo(ADMIN);
        assertThat(committed.closedBy()).isEqualTo(WRITER);
    }

    @Test
    void should_keep_the_first_closer_when_closing_again() {
        var committed = open().commit(BEFORE_EXPIRY, WRITER);
        var rolledBack = open().rollback(BEFORE_EXPIRY, WRITER);

        assertThat(committed.commit(BEFORE_EXPIRY, ADMIN).closedBy()).isEqualTo(WRITER);
        assertThat(rolledBack.closedBy()).isEqualTo(WRITER);
        assertThat(rolledBack.rollback(BEFORE_EXPIRY, ADMIN).closedBy()).isEqualTo(WRITER);
    }

    @Test
    void should_record_no_closer_on_expiry() {
        var extended = open().extend(Duration.ofMinutes(1), BEFORE_EXPIRY, POLICY, ADMIN);
        var expired = extended.expire(AFTER_EXPIRY);
        var rolledBackAfterExpiry = open().rollback(AFTER_EXPIRY, ADMIN);

        assertThat(expired.status()).isEqualTo(EXPIRED);
        assertThat(expired.closedBy()).isNull();
        assertThat(expired.lastExtendedBy()).isEqualTo(ADMIN);
        assertThat(rolledBackAfterExpiry.closedBy()).isNull();
    }

    @Test
    void should_record_nobody_without_actor() {
        var committed = Transaction.open(null, POLICY.resolve(null), OPENED, null)
                .extend(Duration.ofMinutes(5), BEFORE_EXPIRY, POLICY, null)
                .commit(BEFORE_EXPIRY, null);

        assertThat(committed.openedBy()).isNull();
        assertThat(committed.lastExtendedBy()).isNull();
        assertThat(committed.closedBy()).isNull();
    }

    private static Transaction open() {
        return Transaction.open("case-42", POLICY.resolve(null), OPENED, WRITER);
    }
}
