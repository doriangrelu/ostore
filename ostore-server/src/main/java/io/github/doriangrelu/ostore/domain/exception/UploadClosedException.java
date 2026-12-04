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
package io.github.doriangrelu.ostore.domain.exception;

import io.github.doriangrelu.ostore.domain.model.vo.UploadStatus;
import java.util.UUID;

/**
 * L'envoi n'accepte plus rien : il est finalisé ou abandonné, ou sa transaction n'est plus ouverte. Le message ne
 * cite jamais la transaction (ADR-0016).
 */
public final class UploadClosedException extends DomainException {

    public UploadClosedException(UUID id, UploadStatus status) {
        super("Upload %s is %s".formatted(id, status));
    }

    /** Envoi encore ouvert dont la transaction est close ou expirée. */
    public static UploadClosedException transactionClosed(UUID id) {
        return new UploadClosedException(id);
    }

    private UploadClosedException(UUID id) {
        super("Upload %s is closed: its transaction is no longer open".formatted(id));
    }
}
