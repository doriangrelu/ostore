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
package io.github.doriangrelu.ostore.application.port.out;

import io.github.doriangrelu.ostore.domain.model.Upload;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Stockage des envois en plusieurs parties et de leurs parties. Les écritures d'un envoi se font sous son verrou
 * ({@link #lock}), dans une {@link UnitOfWork}.
 */
public interface UploadRepository {

    Upload insert(Upload upload);

    Optional<Upload> find(UUID id);

    /** Envoi verrouillé jusqu'à la fin de la transaction SQL courante ({@code FOR UPDATE}). */
    Optional<Upload> lock(UUID id);

    /**
     * Enregistre une partie, ou remplace celle de même numéro.
     *
     * @return la partie remplacée, dont le blob est à purger
     */
    Optional<UploadPart> upsertPart(UUID uploadId, UploadPart part);

    /** Parties reçues, par numéro croissant. */
    List<UploadPart> parts(UUID uploadId);

    /** Taille totale des parties reçues, sauf celle du numéro donné (qu'une nouvelle partie remplacerait). */
    long receivedSize(UUID uploadId, int exceptPartNumber);

    /** Retire les parties de l'envoi et les renvoie, pour purger leurs blobs. */
    List<UploadPart> deleteParts(UUID uploadId);

    void markCompleted(UUID uploadId);

    void markAborted(UUID uploadId);
}
