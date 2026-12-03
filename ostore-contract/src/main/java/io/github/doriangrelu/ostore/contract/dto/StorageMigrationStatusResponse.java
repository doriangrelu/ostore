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
package io.github.doriangrelu.ostore.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Dernier changement de réglages de stockage d'un bucket et progression de sa migration (ADR-0019 §3).
 *
 * @param mode mode choisi au dernier changement
 * @param revision révision de stockage visée par ce changement
 * @param pending blobs encore à déplacer
 * @param moved blobs déplacés depuis ce changement
 * @param failed blobs dont le déplacement a échoué trop souvent ; ils restent à leur ancien emplacement, lisibles
 * @param startedAt date du changement
 * @param finishedAt date à laquelle plus aucun blob n'était à déplacer ; absente tant qu'il en reste
 */
@Schema(description = "Last change of the storage settings of a bucket and progress of its migration")
public record StorageMigrationStatusResponse(
        @Schema(description = "Mode chosen at the last change")
        StorageMigration mode,

        @Schema(description = "Storage revision targeted by that change")
        long revision,

        @Schema(description = "Blobs still to move") long pending,

        @Schema(description = "Blobs moved since that change")
        long moved,

        @Schema(description = "Blobs whose move failed too often; they stay readable at their former place")
        long failed,

        @Schema(description = "Date of the change") Instant startedAt,

        @Schema(description = "Date when no blob was left to move, absent while some are") @Nullable
        Instant finishedAt) {}
