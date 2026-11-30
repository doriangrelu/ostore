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

import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;

/**
 * File des blobs à supprimer physiquement. La suppression est asynchrone, idempotente et rejouée en cas
 * d'échec (ADR-0006) : la base reste la source de vérité, le stockage est nettoyé ensuite.
 */
public interface BlobPurgeQueue {

    /**
     * Planifie la suppression d'un blob remplacé ou supprimé, après le délai de grâce : un lecteur qui a commencé à le
     * lire peut finir sa lecture. Fait partie de la transaction de l'appelant.
     */
    void schedule(BlobLocation location);

    /**
     * Enregistre, <b>avant</b> d'écrire un blob, l'intention de le purger si son objet n'est jamais enregistré (échec,
     * arrêt du serveur) : validée aussitôt, hors de toute transaction de l'appelant, à l'échéance du délai des
     * orphelins.
     */
    void reserve(BlobLocation location);

    /**
     * Annule l'intention de purge d'un blob : son objet est enregistré. Fait partie de la transaction de l'appelant.
     * Une intention déjà prise en charge par le job (échéance passée) ne s'annule plus : le blob est peut-être déjà
     * supprimé.
     *
     * @return {@code true} si l'intention est annulée ; {@code false} si elle n'existe plus ou est prise en charge
     */
    boolean cancel(BlobLocation location);

    /** Avance l'intention de purge d'un blob à maintenant : son écriture ou son enregistrement a échoué. */
    void release(BlobLocation location);
}
