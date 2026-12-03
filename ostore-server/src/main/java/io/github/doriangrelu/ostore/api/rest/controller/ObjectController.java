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

import static io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper.contentHeaders;
import static io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper.fromContinuationToken;
import static io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper.toListResponse;
import static io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper.toMetadata;
import static io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper.toName;
import static io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper.toResponse;
import static io.github.doriangrelu.ostore.api.rest.mapper.ObjectDtoMapper.toStorageResponse;
import static io.github.doriangrelu.ostore.api.rest.mapper.TransactionDtoMapper.toTransactionMode;

import io.github.doriangrelu.ostore.application.command.CopyObjectCommand;
import io.github.doriangrelu.ostore.application.command.CreateObjectCommand;
import io.github.doriangrelu.ostore.application.command.ReplaceObjectCommand;
import io.github.doriangrelu.ostore.application.port.in.ObjectUseCases;
import io.github.doriangrelu.ostore.contract.api.ObjectApi;
import io.github.doriangrelu.ostore.contract.dto.CopyObjectRequest;
import io.github.doriangrelu.ostore.contract.dto.ObjectListResponse;
import io.github.doriangrelu.ostore.contract.dto.ObjectResponse;
import io.github.doriangrelu.ostore.contract.dto.ObjectStorageResponse;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.model.vo.RangeRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Adaptateur REST des objets : mapping HTTP, validation et documentation viennent du contrat.
 *
 * <p>Les contenus sont servis par un {@link InputStreamResource} dont la taille est fixée par l'en-tête
 * {@code Content-Length} : Spring les transmet en flux, sans lire le contenu pour en calculer la taille.
 */
@RestController
public class ObjectController implements ObjectApi {

    private final ObjectUseCases objects;

    public ObjectController(ObjectUseCases objects) {
        this.objects = objects;
    }

    @Override
    public ObjectResponse create(
            String bucket,
            @Nullable String name,
            long contentLength,
            @Nullable String contentType,
            @Nullable List<String> metadata,
            @Nullable UUID transactionId,
            @Nullable String pendingTtl,
            InputStreamResource content) {
        var command = new CreateObjectCommand(
                new BucketName(bucket),
                toName(name),
                contentLength,
                contentType,
                toMetadata(metadata),
                toTransactionMode(transactionId, pendingTtl),
                open(content));
        return toResponse(objects.create(command));
    }

    @Override
    public ObjectListResponse list(
            String bucket, @Nullable String namePrefix, int limit, @Nullable String continuationToken) {
        var page = objects.list(new BucketName(bucket), namePrefix, fromContinuationToken(continuationToken), limit);
        return toListResponse(bucket, namePrefix, page);
    }

    @Override
    public ObjectResponse metadata(UUID id, @Nullable UUID transactionId) {
        return toResponse(objects.get(id, transactionId));
    }

    @Override
    public ObjectStorageResponse storage(UUID id, @Nullable UUID transactionId) {
        return toStorageResponse(objects.locate(id, transactionId));
    }

    @Override
    public ResponseEntity<Resource> content(UUID id, @Nullable String range, @Nullable UUID transactionId) {
        var content = objects.open(id, RangeRequest.parse(range), transactionId);
        var headers = contentHeaders(content.object());
        // InputStreamResource exactement, jamais une sous-classe : Spring ne réinterprète alors pas un en-tête
        // Range que nous avons ignoré, ce qui lui ferait lire tout le flux pour en mesurer la taille.
        Resource body = new InputStreamResource(content.stream());
        return content.range()
                .map(served -> ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                        .headers(headers)
                        .header(
                                HttpHeaders.CONTENT_RANGE,
                                "bytes %d-%d/%d".formatted(served.start(), served.end(), served.totalSize()))
                        .contentLength(served.length())
                        .body(body))
                .orElseGet(() -> ResponseEntity.ok()
                        .headers(headers)
                        .contentLength(content.object().size())
                        .body(body));
    }

    @Override
    public ObjectResponse replace(
            UUID id,
            @Nullable String name,
            long contentLength,
            @Nullable String contentType,
            @Nullable List<String> metadata,
            @Nullable UUID transactionId,
            @Nullable String pendingTtl,
            InputStreamResource content) {
        var command = new ReplaceObjectCommand(
                id,
                toName(name),
                contentLength,
                contentType,
                toMetadata(metadata),
                toTransactionMode(transactionId, pendingTtl),
                open(content));
        return toResponse(objects.replace(command));
    }

    @Override
    public ObjectResponse copy(
            UUID id, @Nullable UUID transactionId, @Nullable String pendingTtl, CopyObjectRequest request) {
        var targetBucket =
                Optional.ofNullable(request.targetBucket()).map(BucketName::new).orElse(null);
        var command = new CopyObjectCommand(
                id, targetBucket, toName(request.name()), toTransactionMode(transactionId, pendingTtl));
        return toResponse(objects.copy(command));
    }

    @Override
    public void delete(UUID id, @Nullable UUID transactionId) {
        objects.delete(id, transactionId);
    }

    private static InputStream open(InputStreamResource content) {
        try {
            return content.getInputStream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
