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

import java.util.UUID;

/**
 * Un envoi en plusieurs parties est encore ouvert : l'objet visé n'a pas encore de contenu, il ne peut être lu, copié,
 * remplacé ni supprimé, et sa transaction ne peut être validée. Le client finalise ou abandonne l'envoi. Le message ne
 * cite jamais la transaction (ADR-0016).
 */
public final class UploadInProgressException extends DomainException {

    /** Contenu de l'objet demandé pendant son envoi. */
    public UploadInProgressException(UUID objectId) {
        super("Object %s is being uploaded in parts".formatted(objectId));
    }

    private UploadInProgressException() {
        super("The transaction has an upload in parts still open");
    }

    /** Validation d'une transaction dont un envoi est encore ouvert. */
    public static UploadInProgressException inTransaction() {
        return new UploadInProgressException();
    }
}
