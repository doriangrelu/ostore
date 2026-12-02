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

import io.github.doriangrelu.ostore.domain.model.vo.StorageLocation;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Réglages de stockage d'un bucket (ADR-0019 §2) : stratégie de chemins et emplacement de ses nouveaux blobs, et
 * révision incrémentée à chaque changement. Les blobs existants gardent leur chemin, enregistré en base.
 *
 * @param layout stratégie de chemins ; {@code null} = celle de l'instance de driver
 * @param location emplacement relatif dans l'instance
 * @param revision révision des réglages
 */
public record BucketStorage(@Nullable String layout, StorageLocation location, long revision) {

    /** Réglages d'un bucket qui n'en fixe aucun : ceux de son instance, à sa racine. */
    public static final BucketStorage DEFAULT = new BucketStorage(null, StorageLocation.ROOT, 0);

    public BucketStorage {
        Objects.requireNonNull(location, "location");
        if (revision < 0) {
            throw new IllegalArgumentException("revision must be positive: " + revision);
        }
    }

    /** Nouveaux réglages : la révision n'avance que s'ils changent. */
    public BucketStorage change(@Nullable String newLayout, StorageLocation newLocation) {
        if (Objects.equals(layout, newLayout) && location.equals(newLocation)) {
            return this;
        }
        return new BucketStorage(newLayout, newLocation, revision + 1);
    }
}
