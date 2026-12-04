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
package io.github.doriangrelu.ostore.api.rest.controller;

import static io.github.doriangrelu.ostore.api.rest.mapper.TransactionDtoMapper.toTransactionMode;
import static io.github.doriangrelu.ostore.api.rest.mapper.UploadDtoMapper.toCommand;
import static io.github.doriangrelu.ostore.api.rest.mapper.UploadDtoMapper.toReplacementCommand;
import static io.github.doriangrelu.ostore.api.rest.mapper.UploadDtoMapper.toResponse;

import io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper;
import io.github.doriangrelu.ostore.application.command.PutPartCommand;
import io.github.doriangrelu.ostore.application.port.in.UploadUseCases;
import io.github.doriangrelu.ostore.contract.api.UploadApi;
import io.github.doriangrelu.ostore.contract.dto.CompleteUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.ObjectResponse;
import io.github.doriangrelu.ostore.contract.dto.PartResponse;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.UploadResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.InputStreamResource;
import org.springframework.web.bind.annotation.RestController;

/** Adaptateur REST des envois en plusieurs parties : mapping HTTP, validation et documentation viennent du contrat. */
@RestController
public class UploadController implements UploadApi {

    private final UploadUseCases uploads;

    public UploadController(UploadUseCases uploads) {
        this.uploads = uploads;
    }

    @Override
    public UploadResponse start(
            String bucket, @Nullable UUID transactionId, @Nullable String pendingTtl, StartUploadRequest request) {
        return toResponse(uploads.start(toCommand(bucket, request, toTransactionMode(transactionId, pendingTtl))));
    }

    @Override
    public UploadResponse startReplacement(
            UUID id, @Nullable UUID transactionId, @Nullable String pendingTtl, StartUploadRequest request) {
        return toResponse(
                uploads.start(toReplacementCommand(id, request, toTransactionMode(transactionId, pendingTtl))));
    }

    @Override
    public PartResponse putPart(UUID uploadId, int partNumber, long contentLength, InputStreamResource content) {
        try {
            var command = new PutPartCommand(uploadId, partNumber, contentLength, content.getInputStream());
            return toResponse(uploads.putPart(command));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public UploadResponse get(UUID uploadId) {
        return toResponse(uploads.get(uploadId));
    }

    @Override
    public ObjectResponse complete(UUID uploadId, CompleteUploadRequest request) {
        return ObjectDtoMapper.toResponse(uploads.complete(toCommand(uploadId, request)));
    }

    @Override
    public void abort(UUID uploadId) {
        uploads.abort(uploadId);
    }
}
