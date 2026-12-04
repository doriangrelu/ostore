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
package io.github.doriangrelu.ostore.api.rest.mapper;

import io.github.doriangrelu.ostore.application.command.CompleteUploadCommand;
import io.github.doriangrelu.ostore.application.command.StartUploadCommand;
import io.github.doriangrelu.ostore.application.command.TransactionMode;
import io.github.doriangrelu.ostore.application.result.UploadDetails;
import io.github.doriangrelu.ostore.contract.dto.CompleteUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.PartResponse;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.UploadResponse;
import io.github.doriangrelu.ostore.contract.dto.UploadStatus;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectMetadata;
import io.github.doriangrelu.ostore.domain.model.vo.PartList;
import java.util.UUID;

/** Conversion entre envois en plusieurs parties du domaine et DTO du contrat. */
public final class UploadDtoMapper {

    private UploadDtoMapper() {}

    public static StartUploadCommand toCommand(String bucket, StartUploadRequest request, TransactionMode mode) {
        return new StartUploadCommand(
                new BucketName(bucket),
                ObjectDtoMapper.toName(request.name()),
                request.contentType(),
                metadataOf(request),
                mode,
                null);
    }

    /** Démarrage d'un envoi qui remplace le contenu de l'objet {@code id}. */
    public static StartUploadCommand toReplacementCommand(UUID id, StartUploadRequest request, TransactionMode mode) {
        return new StartUploadCommand(
                null, ObjectDtoMapper.toName(request.name()), request.contentType(), metadataOf(request), mode, id);
    }

    public static CompleteUploadCommand toCommand(UUID uploadId, CompleteUploadRequest request) {
        var parts = request.parts().stream()
                .map(part -> new PartList.Requested(part.partNumber(), part.etag()))
                .toList();
        return new CompleteUploadCommand(uploadId, parts);
    }

    public static UploadResponse toResponse(UploadDetails details) {
        var upload = details.upload();
        return new UploadResponse(
                upload.id(),
                upload.objectId(),
                upload.transactionId(),
                details.expiresAt(),
                details.minPartSize(),
                UploadStatus.valueOf(upload.status().name()),
                details.parts().stream().map(UploadDtoMapper::toResponse).toList());
    }

    public static PartResponse toResponse(UploadPart part) {
        return new PartResponse(part.partNumber(), part.size(), part.md5Hex());
    }

    private static ObjectMetadata metadataOf(StartUploadRequest request) {
        return request.metadata() == null ? ObjectMetadata.EMPTY : ObjectMetadata.of(request.metadata());
    }
}
