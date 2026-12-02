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
package io.github.doriangrelu.ostore.domain.model;

import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.util.Identifiers;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Bucket : conteneur logique d'objets.
 *
 * @param id identifiant technique (UUID v7)
 * @param name nom unique
 * @param driverId driver de stockage physique des objets du bucket
 * @param storage réglages de stockage de ses nouveaux blobs (ADR-0019 §2)
 * @param createdAt date de création, à la microseconde (précision commune à PostgreSQL et Oracle :
 *     la valeur renvoyée à la création est ainsi identique à celle relue ensuite)
 */
public record Bucket(UUID id, BucketName name, String driverId, BucketStorage storage, Instant createdAt) {

    public Bucket {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(driverId, "driverId");
        Objects.requireNonNull(storage, "storage");
        createdAt = Objects.requireNonNull(createdAt, "createdAt").truncatedTo(ChronoUnit.MICROS);
    }

    /** Crée un nouveau bucket, stocké par le driver donné, avec les réglages de ce driver. */
    public static Bucket create(BucketName name, String driverId, Instant now) {
        return create(name, driverId, BucketStorage.DEFAULT, now);
    }

    /** Crée un nouveau bucket, stocké par le driver donné, avec ses réglages de stockage. */
    public static Bucket create(BucketName name, String driverId, BucketStorage storage, Instant now) {
        return new Bucket(Identifiers.newId(now), name, driverId, storage, now);
    }

    /** Le même bucket, avec ces réglages de stockage. */
    public Bucket withStorage(BucketStorage newStorage) {
        return new Bucket(id, name, driverId, newStorage, createdAt);
    }
}
