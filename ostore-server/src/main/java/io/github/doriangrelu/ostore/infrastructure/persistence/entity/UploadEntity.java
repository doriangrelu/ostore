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
package io.github.doriangrelu.ostore.infrastructure.persistence.entity;

import io.github.doriangrelu.ostore.domain.model.Upload;
import io.github.doriangrelu.ostore.domain.model.vo.UploadStatus;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Ligne de la table {@code OST_UPLOAD}. Ses parties ({@code OST_UPLOAD_PART}) ne font pas partie de l'agrégat : une
 * partie s'écrit seule, sans réécrire les autres. Les booléens sont des entiers {@code 0}/{@code 1}, communs aux deux
 * SGBD. Une version nulle signifie « nouvelle ligne à insérer ».
 */
@Table("OST_UPLOAD")
public record UploadEntity(
        @Id UUID id,
        UUID bucketId,
        UUID objectId,
        int replaces,
        UUID transactionId,
        int autoCommit,
        String status,
        Instant createdAt,
        @Version @Nullable Long version) {

    public static UploadEntity newRow(Upload upload) {
        return new UploadEntity(
                upload.id(),
                upload.bucketId(),
                upload.objectId(),
                flag(upload.replaces()),
                upload.transactionId(),
                flag(upload.autoCommit()),
                upload.status().name(),
                upload.createdAt(),
                null);
    }

    public Upload toDomain() {
        return new Upload(
                id,
                bucketId,
                objectId,
                replaces == 1,
                transactionId,
                autoCommit == 1,
                UploadStatus.valueOf(status),
                createdAt);
    }

    private static int flag(boolean value) {
        return value ? 1 : 0;
    }
}
