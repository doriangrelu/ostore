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

import java.util.UUID;

/**
 * Envois en plusieurs parties encore ouverts, vus des objets et des transactions : un objet dont l'envoi est ouvert
 * n'a pas encore de contenu, et une transaction ne se clôt pas sans tenir compte de ses envois. Port étroit, distinct
 * des cas d'usage des envois, qui eux s'appuient sur les objets et les transactions.
 */
public interface OpenUploads {

    /**
     * Indique si un envoi ouvert vise l'objet donné (création ou remplacement).
     *
     * @param objectId identifiant public de l'objet ({@link io.github.doriangrelu.ostore.domain.model.StoredObject#publicId()})
     */
    boolean existsForObject(UUID objectId);

    /** Indique si la transaction a au moins un envoi ouvert. */
    boolean existsInTransaction(UUID transactionId);

    /**
     * Annulation, expiration : abandonne les envois ouverts de la transaction, verrouillée par l'appelant. Leurs
     * parties sont retirées et leurs blobs planifiés pour purge, dans l'unité de travail courante ; chaque envoi est
     * verrouillé avant, après la transaction (ordre du commit et de la finalisation).
     */
    void abortAll(UUID transactionId);
}
