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

import io.github.doriangrelu.ostore.application.result.BucketDetails;
import io.github.doriangrelu.ostore.domain.exception.BucketAlreadyExistsException;
import io.github.doriangrelu.ostore.domain.exception.BucketNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.UnknownStorageDriverException;
import io.github.doriangrelu.ostore.domain.model.Bucket;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Cas d'usage des buckets, appelés par l'API REST. */
public interface BucketUseCases {

    /**
     * Crée un bucket, stocké par le driver par défaut.
     *
     * @throws BucketAlreadyExistsException si le nom est déjà pris
     */
    default Bucket create(BucketName name) {
        return create(name, null);
    }

    /**
     * Crée un bucket, stocké par le driver donné, ou par le driver par défaut si {@code driverId} est
     * {@code null} ou blanc.
     *
     * @throws BucketAlreadyExistsException si le nom est déjà pris
     * @throws UnknownStorageDriverException si le driver demandé n'est pas configuré
     */
    Bucket create(BucketName name, @Nullable String driverId);

    /**
     * Retourne le bucket portant ce nom.
     *
     * @throws BucketNotFoundException s'il n'existe pas
     */
    Bucket get(BucketName name);

    /**
     * Bucket et usage de ses objets validés (nombre, volume), calculé à la demande.
     *
     * @throws BucketNotFoundException si le bucket n'existe pas
     */
    BucketDetails details(BucketName name);

    /** Tous les buckets, triés par nom. */
    List<Bucket> list();

    /**
     * Supprime un bucket.
     *
     * @throws BucketNotFoundException s'il n'existe pas
     */
    void delete(BucketName name);
}
