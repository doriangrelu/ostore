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

import static java.nio.charset.StandardCharsets.UTF_8;

import io.github.doriangrelu.ostore.application.result.ObjectLocation;
import io.github.doriangrelu.ostore.application.result.ObjectPage;
import io.github.doriangrelu.ostore.contract.constant.OStoreHeaders;
import io.github.doriangrelu.ostore.contract.dto.ObjectListResponse;
import io.github.doriangrelu.ostore.contract.dto.ObjectResponse;
import io.github.doriangrelu.ostore.contract.dto.ObjectStatus;
import io.github.doriangrelu.ostore.contract.dto.ObjectStorageResponse;
import io.github.doriangrelu.ostore.contract.dto.ObjectSummaryResponse;
import io.github.doriangrelu.ostore.domain.exception.InvalidContinuationTokenException;
import io.github.doriangrelu.ostore.domain.exception.InvalidMetadataException;
import io.github.doriangrelu.ostore.domain.model.ObjectSummary;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectMetadata;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectName;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.util.UriUtils;

/** Conversion entre objets du domaine, DTO du contrat et en-têtes HTTP. */
public final class ObjectDtoMapper {

    private static final String NO_SNIFF_HEADER = "X-Content-Type-Options";
    private static final String NO_SNIFF = "nosniff";
    private static final String CONTENT_SECURITY_POLICY_HEADER = "Content-Security-Policy";
    private static final String SANDBOX_POLICY = "sandbox; default-src 'none'";

    private ObjectDtoMapper() {}

    /** Représentation publique : un remplacement en attente se présente sous l'identifiant de l'objet visé. */
    public static ObjectStorageResponse toStorageResponse(ObjectLocation location) {
        var object = location.object();
        return new ObjectStorageResponse(
                object.publicId(),
                object.blob().driverId(),
                location.driverType(),
                object.blob().path(),
                location.address(),
                object.storageRevision(),
                location.bucketRevision());
    }

    public static ObjectResponse toResponse(StoredObject object) {
        return new ObjectResponse(
                object.publicId(),
                nameOf(object.name()),
                object.size(),
                object.etag(),
                object.contentType(),
                ObjectStatus.valueOf(object.status().name()),
                object.transactionId(),
                object.createdAt(),
                object.updatedAt(),
                object.metadata().entries());
    }

    /**
     * Page d'objets.
     *
     * @param bucket bucket listé, {@code null} pour les objets d'une transaction
     */
    public static ObjectListResponse toListResponse(
            @Nullable String bucket, @Nullable String namePrefix, ObjectPage page) {
        return new ObjectListResponse(
                bucket,
                namePrefix,
                page.objects().stream().map(ObjectDtoMapper::toSummary).toList(),
                page.resumeAfter().map(UUID::toString).orElse(null));
    }

    /** Nom optionnel reçu en paramètre ; une valeur vide équivaut à une absence. */
    public static @Nullable ObjectName toName(@Nullable String name) {
        return Optional.ofNullable(name)
                .filter(value -> !value.isEmpty())
                .map(ObjectName::new)
                .orElse(null);
    }

    /**
     * Position de reprise portée par un jeton de continuation.
     *
     * @throws InvalidContinuationTokenException si le jeton n'a pas été émis par OStore
     */
    public static Optional<UUID> fromContinuationToken(@Nullable String token) {
        return Optional.ofNullable(token).filter(value -> !value.isBlank()).map(ObjectDtoMapper::positionOf);
    }

    private static UUID positionOf(String token) {
        try {
            return UUID.fromString(token);
        } catch (IllegalArgumentException e) {
            throw new InvalidContinuationTokenException(token);
        }
    }

    /**
     * Métadonnées reçues dans les en-têtes {@code X-OStore-Meta: nom=valeur} ; la valeur est percent-décodée.
     */
    public static ObjectMetadata toMetadata(@Nullable List<String> headers) {
        if (headers == null) {
            return ObjectMetadata.EMPTY;
        }
        return ObjectMetadata.parse(
                headers.stream().map(ObjectDtoMapper::decodeValue).toList());
    }

    /**
     * En-têtes de réponse décrivant un objet servi en contenu. Le contenu n'est jamais affiché par le navigateur
     * (ADR-0015 §3) : son type est choisi par le client qui l'a déposé, et une page HTML ou un SVG exécuterait son
     * script sur l'origine de l'API et de la console. Il est donc proposé au téléchargement, sous le nom de l'objet
     * ou à défaut son identifiant, sans détection de type, dans un bac à sable sans aucune ressource.
     */
    public static HttpHeaders contentHeaders(StoredObject object) {
        var headers = new HttpHeaders();
        headers.setETag("\"" + object.etag() + "\"");
        headers.setLastModified(object.updatedAt());
        headers.set(HttpHeaders.CONTENT_TYPE, object.contentType());
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        headers.set(OStoreHeaders.RESOURCE_ID, object.publicId().toString());
        if (object.transactionId() != null) {
            headers.set(OStoreHeaders.TRANSACTION_ID, object.transactionId().toString());
        }
        var fileName = object.name() != null
                ? object.name().value()
                : object.publicId().toString();
        headers.setContentDisposition(
                ContentDisposition.attachment().filename(fileName, UTF_8).build());
        headers.set(NO_SNIFF_HEADER, NO_SNIFF);
        headers.set(CONTENT_SECURITY_POLICY_HEADER, SANDBOX_POLICY);
        object.metadata()
                .entries()
                .forEach((name, value) -> headers.add(OStoreHeaders.META, name + "=" + UriUtils.encode(value, UTF_8)));
        return headers;
    }

    private static ObjectSummaryResponse toSummary(ObjectSummary summary) {
        return new ObjectSummaryResponse(
                summary.id(),
                nameOf(summary.name()),
                summary.size(),
                summary.etag(),
                summary.contentType(),
                ObjectStatus.valueOf(summary.status().name()),
                summary.updatedAt());
    }

    private static @Nullable String nameOf(@Nullable ObjectName name) {
        return name != null ? name.value() : null;
    }

    private static String decodeValue(String header) {
        int separator = header.indexOf('=');
        if (separator < 0) {
            return header;
        }
        try {
            return header.substring(0, separator + 1) + UriUtils.decode(header.substring(separator + 1), UTF_8);
        } catch (IllegalArgumentException e) {
            throw new InvalidMetadataException("invalid percent-encoding in '%s'".formatted(header));
        }
    }
}
