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
package io.github.doriangrelu.ostore.application.result;

import io.github.doriangrelu.ostore.domain.model.StorageMigrationMode;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Dernier changement de réglages de stockage d'un bucket et progression de sa migration (ADR-0019 §3).
 *
 * @param mode mode choisi
 * @param revision révision de stockage visée
 * @param pending blobs encore à déplacer
 * @param moved blobs déplacés depuis ce changement
 * @param failed blobs dont le déplacement a échoué trop souvent
 * @param startedAt date du changement
 * @param finishedAt date à laquelle la file du bucket s'est vidée, {@code null} tant qu'il reste des blobs
 */
public record BucketMigration(
        StorageMigrationMode mode,
        long revision,
        long pending,
        long moved,
        long failed,
        Instant startedAt,
        @Nullable Instant finishedAt) {}
