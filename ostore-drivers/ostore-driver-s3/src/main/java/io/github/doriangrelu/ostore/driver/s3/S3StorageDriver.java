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
import java.util.function.Function;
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
 * téléchargement fermé avant la fin abandonne sa connexion plutôt que de lire le reste de l'objet. Une copie est
 * faite par S3 lui-même ({@code CopyObject}, ou {@code UploadPartCopy} au-delà du seuil), sans transiter par le
 * serveur ; il en va de même d'un assemblage de blobs ({@code UploadPartCopy} puis {@code CompleteMultipartUpload}),
 * dès que S3 l'accepte (ADR-0018).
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
    public boolean copy(BlobPath source, BlobPath target) {
        var size = sizeOf(source);
        try {
            if (multipart.appliesTo(size)) {
                copyInParts(objectKey(source), objectKey(target), size);
            } else {
                client.copyObject(request -> request.sourceBucket(bucket)
                        .sourceKey(objectKey(source))
                        .destinationBucket(bucket)
                        .destinationKey(objectKey(target)));
            }
            return true;
        } catch (SdkException e) {
            throw new StorageException("Unable to copy blob " + source + " to " + target + " in s3://" + bucket, e);
        }
    }

    /**
     * Assemble les parties par {@code UploadPartCopy}, sans transit par le serveur. S3 impose au moins 5 Mio à chaque
     * partie sauf la dernière, et 10 000 parties au plus : sinon l'assemblage est décliné (nul besoin d'écrire quoi
     * que ce soit, le serveur assemblera en flux). Une partie de plus de 5 Gio est copiée par plages égales.
     */
    @Override
    public boolean compose(List<BlobPath> parts, BlobPath target) {
        var sizes = parts.stream().map(this::sizeOf).toList();
        var copies = composeCopies(parts, sizes);
        if (copies.isEmpty()) {
            return false;
        }
        try {
            multipartUpload(objectKey(target), uploadId -> copyRanges(copies, objectKey(target), uploadId));
            return true;
        } catch (SdkException e) {
            throw new StorageException(
                    "Unable to compose " + parts.size() + " parts into " + target + " in s3://" + bucket, e);
        }
    }

    /** Copies de plages à faire, dans l'ordre ; vide si S3 ne peut pas assembler ces parties. */
    private List<RangeCopy> composeCopies(List<BlobPath> parts, List<Long> sizes) {
        var copies = new ArrayList<RangeCopy>();
        for (int i = 0; i < parts.size(); i++) {
            var size = sizes.get(i);
            if (size < S3Multipart.MIN_PART_SIZE && i < parts.size() - 1) {
                return List.of();
            }
            var chunks = Math.max(1, Math.ceilDiv(size, S3Multipart.MAX_PART_SIZE));
            var chunkSize = Math.ceilDiv(size, chunks);
            for (long start = 0; start < size; start += chunkSize) {
                copies.add(new RangeCopy(objectKey(parts.get(i)), start, Math.min(start + chunkSize, size) - 1));
            }
        }
        return copies.size() > S3Multipart.MAX_PARTS ? List.of() : copies;
    }

    private List<CompletedPart> copyRanges(List<RangeCopy> copies, String targetKey, String uploadId) {
        var parts = new ArrayList<CompletedPart>();
        for (int i = 0; i < copies.size(); i++) {
            var number = i + 1;
            var copy = copies.get(i);
            var etag = client.uploadPartCopy(request -> request.sourceBucket(bucket)
                            .sourceKey(copy.sourceKey())
                            .destinationBucket(bucket)
                            .destinationKey(targetKey)
                            .uploadId(uploadId)
                            .partNumber(number)
                            .copySourceRange("bytes=%d-%d".formatted(copy.start(), copy.end())))
                    .copyPartResult()
                    .eTag();
            parts.add(CompletedPart.builder().partNumber(number).eTag(etag).build());
        }
        return parts;
    }

    /** Plage d'octets d'un objet source à copier dans une partie de l'assemblage. */
    private record RangeCopy(String sourceKey, long start, long end) {}

    /** Taille d'un blob ; seule son absence devient {@link BlobNotFoundException}. */
    private long sizeOf(BlobPath key) {
        try {
            return client.headObject(request -> request.bucket(bucket).key(objectKey(key)))
                    .contentLength();
        } catch (S3Exception e) {
            if (e.statusCode() == NOT_FOUND) {
                throw new BlobNotFoundException(key);
            }
            throw new StorageException("Unable to check blob " + key + " in s3://" + bucket, e);
        } catch (SdkException e) {
            throw new StorageException("Unable to check blob " + key + " in s3://" + bucket, e);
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

    /** Envoi en plusieurs parties, lues dans le flux. */
    private void writeInParts(String objectKey, InputStream content, long size) {
        multipartUpload(objectKey, uploadId -> uploadParts(objectKey, uploadId, content, size));
    }

    /** Copie en plusieurs parties, chacune copiée par S3 depuis une plage de la source. */
    private void copyInParts(String sourceKey, String targetKey, long size) {
        multipartUpload(targetKey, uploadId -> copyParts(sourceKey, targetKey, uploadId, size));
    }

    /**
     * Squelette d'un envoi en plusieurs parties : ouverture, parties fournies par {@code parts}, finalisation. En cas
     * d'échec, l'envoi est abandonné et l'erreur d'origine conservée.
     */
    private void multipartUpload(String objectKey, Function<String, List<CompletedPart>> parts) {
        var uploadId = client.createMultipartUpload(
                        request -> request.bucket(bucket).key(objectKey))
                .uploadId();
        try {
            var completed = parts.apply(uploadId);
            client.completeMultipartUpload(request -> request.bucket(bucket)
                    .key(objectKey)
                    .uploadId(uploadId)
                    .multipartUpload(upload -> upload.parts(completed)));
        } catch (RuntimeException e) {
            abort(objectKey, uploadId, e);
            throw e;
        }
    }

    private List<CompletedPart> copyParts(String sourceKey, String targetKey, String uploadId, long size) {
        var partSize = multipart.partSizeFor(size);
        var parts = new ArrayList<CompletedPart>();
        int partNumber = 1;
        for (long start = 0; start < size; start += partSize, partNumber++) {
            var number = partNumber;
            var range = "bytes=%d-%d".formatted(start, Math.min(start + partSize, size) - 1);
            var etag = client.uploadPartCopy(request -> request.sourceBucket(bucket)
                            .sourceKey(sourceKey)
                            .destinationBucket(bucket)
                            .destinationKey(targetKey)
                            .uploadId(uploadId)
                            .partNumber(number)
                            .copySourceRange(range))
                    .copyPartResult()
                    .eTag();
            parts.add(CompletedPart.builder().partNumber(number).eTag(etag).build());
        }
        return parts;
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

    /** URI {@code s3://<bucket>/<clé>} du blob, sans endpoint ni identifiants. */
    @Override
    public Optional<String> address(BlobPath key) {
        return Optional.of("s3://" + bucket + "/" + objectKey(key));
    }

    private String objectKey(BlobPath key) {
        return prefix + key.value();
    }
}
