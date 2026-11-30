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
package io.github.doriangrelu.ostore.driver.s3;

import io.github.doriangrelu.ostore.driver.spi.StorageDriver;
import io.github.doriangrelu.ostore.driver.spi.exception.BlobNotFoundException;
import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import io.github.doriangrelu.ostore.driver.spi.model.BlobPath;
import io.github.doriangrelu.ostore.driver.spi.model.ByteRange;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Driver de stockage vers Amazon S3 ou tout service compatible (Ceph, Garage, SeaweedFS…).
 *
 * <p>Chaque blob est un objet {@code <prefix><clé du blob>} du bucket configuré. OStore n'utilise ici S3
 * que comme <b>backend</b> ; son API reste en JSON (ADR-0014).
 *
 * <p>Au-delà d'un seuil, un blob est envoyé en plusieurs parties ({@link S3Multipart}) : à mémoire bornée et sans
 * la limite de 5 Gio d'un envoi unique ; un envoi interrompu est abandonné, pour ne laisser aucun fragment. Un
 * téléchargement fermé avant la fin abandonne sa connexion plutôt que de lire le reste de l'objet (ADR-0018).
 */
public final class S3StorageDriver implements StorageDriver, AutoCloseable {

    private static final int NOT_FOUND = 404;

    private final String id;
    private final S3Client client;
    private final String bucket;
    private final String prefix;
    private final S3Multipart multipart;

    public S3StorageDriver(String id, S3Client client, String bucket, String prefix, S3Multipart multipart) {
        this.id = id;
        this.client = client;
        this.bucket = bucket;
        this.prefix = prefix;
        this.multipart = multipart;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public void write(BlobPath key, InputStream content, long size) {
        try {
            if (multipart.appliesTo(size)) {
                writeInParts(objectKey(key), content, size);
            } else {
                client.putObject(
                        request -> request.bucket(bucket).key(objectKey(key)).contentLength(size),
                        RequestBody.fromInputStream(content, size));
            }
        } catch (SdkException | IllegalStateException e) {
            // Le SDK signale un contenu plus court que la taille annoncée par une IllegalStateException.
            throw new StorageException("Unable to write blob " + key + " to s3://" + bucket, e);
        }
    }

    @Override
    public InputStream read(BlobPath key, Optional<ByteRange> range) {
        try {
            return new AbortOnEarlyCloseInputStream(client.getObject(request -> {
                request.bucket(bucket).key(objectKey(key));
                range.ifPresent(r -> request.range("bytes=%d-%d".formatted(r.start(), r.end())));
            }));
        } catch (NoSuchKeyException e) {
            throw new BlobNotFoundException(key);
        } catch (SdkException e) {
            throw new StorageException("Unable to read blob " + key + " from s3://" + bucket, e);
        }
    }

    @Override
    public void delete(BlobPath key) {
        try {
            client.deleteObject(request -> request.bucket(bucket).key(objectKey(key)));
        } catch (SdkException e) {
            throw new StorageException("Unable to delete blob " + key + " from s3://" + bucket, e);
        }
    }

    @Override
    public boolean exists(BlobPath key) {
        try {
            client.headObject(request -> request.bucket(bucket).key(objectKey(key)));
            return true;
        } catch (S3Exception e) {
            if (e.statusCode() == NOT_FOUND) {
                return false;
            }
            throw new StorageException("Unable to check blob " + key + " in s3://" + bucket, e);
        } catch (SdkException e) {
            throw new StorageException("Unable to check blob " + key + " in s3://" + bucket, e);
        }
    }

    @Override
    public void close() {
        client.close();
    }

    /** Envoi en plusieurs parties ; en cas d'échec, l'envoi est abandonné et l'erreur d'origine conservée. */
    private void writeInParts(String objectKey, InputStream content, long size) {
        var uploadId = client.createMultipartUpload(
                        request -> request.bucket(bucket).key(objectKey))
                .uploadId();
        try {
            var parts = uploadParts(objectKey, uploadId, content, size);
            client.completeMultipartUpload(request -> request.bucket(bucket)
                    .key(objectKey)
                    .uploadId(uploadId)
                    .multipartUpload(upload -> upload.parts(parts)));
        } catch (RuntimeException e) {
            abort(objectKey, uploadId, e);
            throw e;
        }
    }

    /**
     * Parties lues une à une dans le flux, chacune copiée dans un fichier temporaire que le SDK peut relire pour
     * réessayer : une seule partie est en cours d'envoi à la fois.
     */
    private List<CompletedPart> uploadParts(String objectKey, String uploadId, InputStream content, long size) {
        var partSize = multipart.partSizeFor(size);
        var parts = new ArrayList<CompletedPart>();
        long remaining = size;
        for (int number = 1; remaining > 0; number++) {
            var partNumber = number;
            var length = Math.min(partSize, remaining);
            try (var part = StagedPart.copy(content, length, multipart.stagingDirectory())) {
                var etag = client.uploadPart(
                                request -> request.bucket(bucket)
                                        .key(objectKey)
                                        .uploadId(uploadId)
                                        .partNumber(partNumber)
                                        .contentLength(length),
                                RequestBody.fromFile(part.file()))
                        .eTag();
                parts.add(CompletedPart.builder()
                        .partNumber(partNumber)
                        .eTag(etag)
                        .build());
            }
            remaining -= length;
        }
        return parts;
    }

    /**
     * Abandonne un envoi en plusieurs parties. Un thread interrompu ferait échouer l'abandon aussitôt : le drapeau
     * d'interruption est levé le temps de l'abandon, puis remis. S'il échoue malgré tout (S3 injoignable), la règle
     * de cycle de vie {@code AbortIncompleteMultipartUpload} du bucket fait le ménage (ADR-0018).
     */
    private void abort(String objectKey, String uploadId, RuntimeException cause) {
        var interrupted = Thread.interrupted();
        try {
            client.abortMultipartUpload(
                    request -> request.bucket(bucket).key(objectKey).uploadId(uploadId));
        } catch (SdkException abortFailure) {
            cause.addSuppressed(abortFailure);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private String objectKey(BlobPath key) {
        return prefix + key.value();
    }
}
