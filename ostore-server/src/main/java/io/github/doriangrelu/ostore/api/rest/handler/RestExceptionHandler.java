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
package io.github.doriangrelu.ostore.api.rest.handler;

import io.github.doriangrelu.ostore.api.rest.controller.BucketController;
import io.github.doriangrelu.ostore.contract.error.ErrorCode;
import io.github.doriangrelu.ostore.domain.exception.BucketAlreadyExistsException;
import io.github.doriangrelu.ostore.domain.exception.BucketNotEmptyException;
import io.github.doriangrelu.ostore.domain.exception.BucketNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.ConcurrentObjectUpdateException;
import io.github.doriangrelu.ostore.domain.exception.ConcurrentStorageUpdateException;
import io.github.doriangrelu.ostore.domain.exception.ConflictingTransactionOptionsException;
import io.github.doriangrelu.ostore.domain.exception.ContentLengthMismatchException;
import io.github.doriangrelu.ostore.domain.exception.DomainException;
import io.github.doriangrelu.ostore.domain.exception.DriverNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.InvalidBucketNameException;
import io.github.doriangrelu.ostore.domain.exception.InvalidContentTypeException;
import io.github.doriangrelu.ostore.domain.exception.InvalidContinuationTokenException;
import io.github.doriangrelu.ostore.domain.exception.InvalidMetadataException;
import io.github.doriangrelu.ostore.domain.exception.InvalidObjectNameException;
import io.github.doriangrelu.ostore.domain.exception.InvalidPartListException;
import io.github.doriangrelu.ostore.domain.exception.InvalidPartNumberException;
import io.github.doriangrelu.ostore.domain.exception.InvalidStorageSettingsException;
import io.github.doriangrelu.ostore.domain.exception.InvalidTtlException;
import io.github.doriangrelu.ostore.domain.exception.MultipartDisabledException;
import io.github.doriangrelu.ostore.domain.exception.ObjectLockedException;
import io.github.doriangrelu.ostore.domain.exception.ObjectNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.ObjectTooLargeException;
import io.github.doriangrelu.ostore.domain.exception.PartTooSmallException;
import io.github.doriangrelu.ostore.domain.exception.RangeNotSatisfiableException;
import io.github.doriangrelu.ostore.domain.exception.StorageDriverNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.TransactionClosedException;
import io.github.doriangrelu.ostore.domain.exception.TransactionNotFoundException;
import io.github.doriangrelu.ostore.domain.exception.UnknownStorageDriverException;
import io.github.doriangrelu.ostore.domain.exception.UploadClosedException;
import io.github.doriangrelu.ostore.domain.exception.UploadInProgressException;
import io.github.doriangrelu.ostore.domain.exception.UploadNotFoundException;
import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Traduit les exceptions métier et de stockage en {@link ProblemDetail} (RFC 9457) portant un {@link ErrorCode}.
 *
 * <p>Limité aux contrôleurs REST.
 */
@RestControllerAdvice(basePackageClasses = BucketController.class)
public class RestExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(RestExceptionHandler.class);

    @ExceptionHandler(DomainException.class)
    ResponseEntity<ProblemDetail> handle(DomainException exception) {
        var code = codeOf(exception);
        var response = ResponseEntity.status(code.httpStatus());
        if (exception instanceof RangeNotSatisfiableException unsatisfiable) {
            // RFC 9110 : une réponse 416 indique la taille réelle du contenu.
            response.header(HttpHeaders.CONTENT_RANGE, "bytes */" + unsatisfiable.size());
        }
        for (var suppressed : exception.getSuppressed()) {
            // Échec secondaire joint à l'erreur métier (ex. purge d'un blob orphelin non planifiée) : sans cette trace,
            // il disparaîtrait avec la réponse 4xx.
            LOG.warn("Secondary failure while handling {}", code, suppressed);
        }
        if (code == ErrorCode.INTERNAL_ERROR) {
            // Défaut de configuration ou du serveur : tracé ici, sans détail interne dans la réponse.
            LOG.error("Internal failure", exception);
            return response.body(problem(code, "Internal error, retry later or contact the administrator"));
        }
        var problem = problem(code, exception.getMessage());
        if (exception instanceof TransactionClosedException closed) {
            // « status » est déjà le code HTTP (RFC 9457) : propriété dédiée.
            problem.setProperty("transactionStatus", closed.status().name());
        }
        return response.body(problem);
    }

    @ExceptionHandler(StorageException.class)
    ResponseEntity<ProblemDetail> handle(StorageException exception) {
        LOG.error("Storage failure", exception);
        return ResponseEntity.internalServerError()
                .body(problem(ErrorCode.STORAGE_ERROR, "The storage backend failed, retry later"));
    }

    /** {@code ProblemDetail} d'une erreur de l'API : statut du code, détail et propriété {@code code}. */
    public static ProblemDetail problem(ErrorCode code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(code.httpStatus()), detail);
        problem.setProperty(ErrorCode.PROPERTY, code.name());
        return problem;
    }

    private static ErrorCode codeOf(DomainException exception) {
        return switch (exception) {
            case InvalidBucketNameException _ -> ErrorCode.INVALID_BUCKET_NAME;
            case InvalidObjectNameException _ -> ErrorCode.INVALID_OBJECT_NAME;
            case InvalidMetadataException _ -> ErrorCode.INVALID_METADATA;
            case InvalidStorageSettingsException _ -> ErrorCode.INVALID_STORAGE_SETTINGS;
            case InvalidContentTypeException _ -> ErrorCode.INVALID_CONTENT_TYPE;
            case ObjectTooLargeException _ -> ErrorCode.OBJECT_TOO_LARGE;
            case ContentLengthMismatchException _ -> ErrorCode.CONTENT_LENGTH_MISMATCH;
            case BucketNotFoundException _ -> ErrorCode.BUCKET_NOT_FOUND;
            case ObjectNotFoundException _ -> ErrorCode.OBJECT_NOT_FOUND;
            case BucketAlreadyExistsException _ -> ErrorCode.BUCKET_ALREADY_EXISTS;
            case BucketNotEmptyException _ -> ErrorCode.BUCKET_NOT_EMPTY;
            case ConcurrentObjectUpdateException _ -> ErrorCode.CONCURRENT_UPDATE;
            case ConcurrentStorageUpdateException _ -> ErrorCode.CONCURRENT_UPDATE;
            case RangeNotSatisfiableException _ -> ErrorCode.RANGE_NOT_SATISFIABLE;
            case InvalidTtlException _ -> ErrorCode.INVALID_TTL;
            case ConflictingTransactionOptionsException _ -> ErrorCode.CONFLICTING_TRANSACTION_HEADERS;
            case TransactionNotFoundException _ -> ErrorCode.TRANSACTION_NOT_FOUND;
            case TransactionClosedException _ -> ErrorCode.TRANSACTION_CLOSED;
            case ObjectLockedException _ -> ErrorCode.OBJECT_LOCKED;
            case InvalidContinuationTokenException _ -> ErrorCode.INVALID_CONTINUATION_TOKEN;
            case UnknownStorageDriverException _ -> ErrorCode.UNKNOWN_STORAGE_DRIVER;
            case DriverNotFoundException _ -> ErrorCode.STORAGE_DRIVER_NOT_FOUND;
            case StorageDriverNotFoundException _ -> ErrorCode.INTERNAL_ERROR;
            case MultipartDisabledException _ -> ErrorCode.MULTIPART_DISABLED;
            case UploadNotFoundException _ -> ErrorCode.UPLOAD_NOT_FOUND;
            case UploadClosedException _ -> ErrorCode.UPLOAD_CLOSED;
            case UploadInProgressException _ -> ErrorCode.UPLOAD_IN_PROGRESS;
            case InvalidPartNumberException _ -> ErrorCode.INVALID_PART_NUMBER;
            case InvalidPartListException _ -> ErrorCode.INVALID_PART_LIST;
            case PartTooSmallException _ -> ErrorCode.PART_TOO_SMALL;
        };
    }
}
