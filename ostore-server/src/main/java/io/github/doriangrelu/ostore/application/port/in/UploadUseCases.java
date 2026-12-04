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

import io.github.doriangrelu.ostore.application.command.CompleteUploadCommand;
import io.github.doriangrelu.ostore.application.command.PutPartCommand;
import io.github.doriangrelu.ostore.application.command.StartUploadCommand;
import io.github.doriangrelu.ostore.application.result.UploadDetails;
import io.github.doriangrelu.ostore.domain.exception.InvalidPartListException;
import io.github.doriangrelu.ostore.domain.exception.InvalidPartNumberException;
import io.github.doriangrelu.ostore.domain.exception.MultipartDisabledException;
import io.github.doriangrelu.ostore.domain.exception.ObjectTooLargeException;
import io.github.doriangrelu.ostore.domain.exception.PartTooSmallException;
import io.github.doriangrelu.ostore.domain.exception.UploadClosedException;
import io.github.doriangrelu.ostore.domain.exception.UploadNotFoundException;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import java.util.UUID;

/**
 * Cas d'usage des envois en plusieurs parties (ADR-0010). Tous lèvent {@link MultipartDisabledException} si les
 * envois sont désactivés ; un envoi inconnu lève {@link UploadNotFoundException}, un envoi clos (ou dont la
 * transaction n'est plus ouverte) {@link UploadClosedException}.
 */
public interface UploadUseCases {

    /**
     * Démarre l'envoi d'un nouvel objet : l'objet est enregistré tout de suite, en attente et sans contenu, dans la
     * transaction de l'envoi.
     */
    UploadDetails start(StartUploadCommand command);

    /**
     * Reçoit une partie, en flux ; un numéro déjà reçu est remplacé et l'ancienne partie purgée.
     *
     * @throws InvalidPartNumberException si le numéro est hors des bornes
     * @throws ObjectTooLargeException si la partie ferait dépasser la taille maximale d'un objet
     */
    UploadPart putPart(PutPartCommand command);

    /** État de l'envoi et parties reçues. */
    UploadDetails get(UUID uploadId);

    /**
     * Assemble les parties de la liste en un seul blob, contenu de l'objet ; les autres parties sont purgées. Sans
     * en-tête transactionnel au démarrage, la transaction de l'envoi est validée : l'objet est actif.
     *
     * @return l'objet, avec son contenu assemblé
     * @throws InvalidPartListException si la liste ne correspond pas aux parties reçues
     * @throws PartTooSmallException si une partie autre que la dernière est trop petite
     * @throws ObjectTooLargeException si la somme des parties dépasse la taille maximale d'un objet
     */
    StoredObject complete(CompleteUploadCommand command);

    /**
     * Abandonne l'envoi : ses parties sont purgées et l'objet en attente retiré ; la transaction interne d'un envoi
     * sans en-tête est annulée. Sans effet sur un envoi déjà abandonné.
     *
     * @throws UploadClosedException si l'envoi est finalisé
     */
    void abort(UUID uploadId);
}
