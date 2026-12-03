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

import io.github.doriangrelu.ostore.application.result.BucketMigration;
import io.github.doriangrelu.ostore.domain.model.StorageMigrationMode;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** File des blobs à déplacer et suivi de la migration de chaque bucket (ADR-0019 §3). */
public interface BlobMigrations {

    /** Enregistre le dernier changement de réglages d'un bucket : mode, révision visée ; remet la progression à zéro. */
    void record(UUID bucketId, StorageMigrationMode mode, long revision, Instant now);

    /** Met en file tous les objets du bucket écrits sous une révision antérieure à {@code revision}. */
    void enqueueOutdated(UUID bucketId, long revision, Instant now);

    /**
     * Met en file un objet qui vient d'être lu, si son bucket migre « à l'accès » vers une révision plus récente
     * que celle de son blob ; sans effet sinon, ou s'il est déjà en file. Ne doit jamais faire échouer la lecture :
     * l'insertion a lieu dans sa propre transaction et ses échecs sont tracés, jamais propagés.
     */
    void enqueueOnAccess(StoredObject object, Instant now);

    /** Retire de la file tous les objets du bucket : sa migration s'arrête. */
    void clear(UUID bucketId);

    /** Compte un blob déplacé vers {@code revision}, si c'est celle de la migration en cours du bucket. */
    void recordMoved(UUID bucketId, long revision);

    /** Dernier changement du bucket et sa progression, s'il y en a eu un. */
    Optional<BucketMigration> find(UUID bucketId);

    /** Oublie la migration d'un bucket supprimé. */
    void forget(UUID bucketId);
}
