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

import io.github.doriangrelu.ostore.infrastructure.persistence.entity.UploadEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.ListCrudRepository;

/** Repository Spring Data JDBC de {@link UploadEntity}. */
public interface UploadEntityRepository extends ListCrudRepository<UploadEntity, UUID> {

    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<UploadEntity> findLockedById(UUID id);

    /** Change le statut d'un envoi, sous son verrou. */
    @Modifying
    @Query("UPDATE OST_UPLOAD SET STATUS = :status, VERSION = VERSION + 1 WHERE ID = :id")
    int updateStatus(UUID id, String status);
}
