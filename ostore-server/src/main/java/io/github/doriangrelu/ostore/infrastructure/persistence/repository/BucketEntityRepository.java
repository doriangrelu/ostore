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
package io.github.doriangrelu.ostore.infrastructure.persistence.repository;

import io.github.doriangrelu.ostore.infrastructure.persistence.entity.BucketEntity;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.data.repository.ListPagingAndSortingRepository;

/** Repository Spring Data JDBC de {@link BucketEntity}. */
public interface BucketEntityRepository
        extends ListCrudRepository<BucketEntity, UUID>, ListPagingAndSortingRepository<BucketEntity, UUID> {

    Optional<BucketEntity> findByName(String name);

    /**
     * Nouveaux réglages de stockage, si la révision lue n'a pas changé entre-temps ; la version avance comme pour
     * toute mise à jour de la ligne.
     *
     * @return nombre de lignes modifiées : 0 si un autre changement l'a emporté
     */
    @Modifying
    @Query(
            "UPDATE OST_BUCKET SET STORAGE_LAYOUT = :layout, STORAGE_LOCATION = :location,"
                    + " STORAGE_REVISION = :revision, VERSION = VERSION + 1 WHERE ID = :id AND STORAGE_REVISION = :expectedRevision")
    int updateStorage(
            UUID id, @Nullable String layout, @Nullable String location, long revision, long expectedRevision);
}
