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

import static io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent.sha256;
import static io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent.stream;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.doriangrelu.ostore.driver.s3.factory.S3StorageDriverFactory;
import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import io.github.doriangrelu.ostore.driver.spi.model.BlobPath;
import java.io.SequenceInputStream;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Envoi en plusieurs parties du driver {@code s3} (ADR-0018 §2), sur Adobe S3Mock, avec un seuil et des parties
 * de 5 Mio (minimum de S3).
 */
@Testcontainers
class S3StorageDriverIT {

    private static final String BUCKET = "ostore-parts";
    private static final int S3MOCK_PORT = 9090;
    private static final long MIB = 1024L * 1024;

    @Container
    private static final GenericContainer<?> S3 =
            new GenericContainer<>("adobe/s3mock:5.2.3").withExposedPorts(S3MOCK_PORT);

    private static S3Client admin;
    private static S3StorageDriver driver;

    @BeforeAll
    static void createBucketAndDriver() {
        var endpoint = "http://%s:%d".formatted(S3.getHost(), S3.getMappedPort(S3MOCK_PORT));
        admin = S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .forcePathStyle(true)
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
        admin.createBucket(request -> request.bucket(BUCKET));
        driver = (S3StorageDriver) new S3StorageDriverFactory()
                .create(
                        "test",
                        Map.of(
                                "bucket", BUCKET,
                                "endpoint", endpoint,
                                "path-style", "true",
                                "access-key", "test",
                                "secret-key", "test",
                                "multipart-threshold-mb", "5",
                                "part-size-mb", "5",
                                // S3Mock assemble les parties à la confirmation : un disque de CI lent y passe du
                                // temps.
                                "socket-timeout", "PT2M"));
    }

    @AfterAll
    static void close() {
        driver.close();
        admin.close();
    }

    @Test
    void should_give_the_s3_uri_of_a_blob_without_endpoint_nor_credentials() {
        var address = driver.address(new BlobPath("2026/12/03/blob.bin"));

        assertThat(address).contains("s3://" + BUCKET + "/2026/12/03/blob.bin");
    }

    @Test
    void should_upload_a_blob_larger_than_the_heap_in_parts() {
        // Given : 160 Mio, plus que le tas des tests de ce module (-Xmx96m) : rien ne peut être tenu en mémoire
        var size = 160 * MIB;
        var key = new BlobPath("parts/" + UUID.randomUUID());

        // When : le blob est envoyé au-delà du seuil
        driver.write(key, stream(size, 5), size);

        // Then : il est relu à l'identique, et S3 l'a reçu en 32 parties (ETag « md5-32 »)
        assertThat(sha256(driver.read(key, Optional.empty()))).isEqualTo(sha256(size, 5));
        var head = admin.headObject(request -> request.bucket(BUCKET).key(key.value()));
        assertThat(head.contentLength()).isEqualTo(size);
        assertThat(head.eTag()).endsWith("-32\"");
    }

    @Test
    void should_copy_a_blob_over_the_threshold_part_by_part_inside_s3() {
        // Given : un blob de 12 Mio, au-delà du seuil
        var size = 12 * MIB;
        var source = new BlobPath("parts/" + UUID.randomUUID());
        var target = new BlobPath("parts/" + UUID.randomUUID());
        driver.write(source, stream(size, 7), size);

        // When : il est copié par le driver
        var copied = driver.copy(source, target);

        // Then : S3 l'a copié lui-même, en trois parties (ETag « md5-3 »), à l'identique
        assertThat(copied).isTrue();
        assertThat(sha256(driver.read(target, Optional.empty()))).isEqualTo(sha256(size, 7));
        assertThat(admin.headObject(request -> request.bucket(BUCKET).key(target.value()))
                        .eTag())
                .endsWith("-3\"");
    }

    @Test
    void should_abort_the_upload_when_the_content_falls_short() {
        var key = new BlobPath("parts/" + UUID.randomUUID());

        // When : le contenu s'arrête avant la taille annoncée, au milieu de la deuxième partie
        assertThatThrownBy(() -> driver.write(key, stream(7 * MIB, 6), 12 * MIB))
                .isInstanceOf(StorageException.class);

        // Then : aucun envoi en plusieurs parties ne reste ouvert, aucun blob n'est créé
        assertThat(admin.listMultipartUploads(request -> request.bucket(BUCKET)).uploads())
                .isEmpty();
        assertThat(driver.exists(key)).isFalse();
    }

    @Test
    void should_compose_parts_inside_s3_and_leave_no_upload_open() {
        // Given : deux parties, la première au minimum de S3 (6 Mio) et la dernière toute petite
        var first = new BlobPath("parts/" + UUID.randomUUID());
        var last = new BlobPath("parts/" + UUID.randomUUID());
        var target = new BlobPath("parts/" + UUID.randomUUID());
        driver.write(first, stream(6 * MIB, 20), 6 * MIB);
        driver.write(last, stream(1024, 21), 1024);

        // When : elles sont assemblées
        var composed = driver.compose(List.of(first, last), target);

        // Then : S3 a assemblé lui-même la concaténation, parties intactes, sans envoi resté ouvert
        assertThat(composed).isTrue();
        assertThat(sha256(driver.read(target, Optional.empty())))
                .isEqualTo(sha256(new SequenceInputStream(stream(6 * MIB, 20), stream(1024, 21))));
        assertThat(sha256(driver.read(first, Optional.empty()))).isEqualTo(sha256(6 * MIB, 20));
        assertThat(driver.exists(last)).isTrue();
        assertThat(admin.listMultipartUploads(request -> request.bucket(BUCKET)).uploads())
                .isEmpty();
    }

    @Test
    void should_decline_to_compose_when_a_part_but_the_last_is_below_the_s3_minimum() {
        // Given : une première partie de 1 Mio, sous les 5 Mio exigés par S3
        var first = new BlobPath("parts/" + UUID.randomUUID());
        var last = new BlobPath("parts/" + UUID.randomUUID());
        var target = new BlobPath("parts/" + UUID.randomUUID());
        driver.write(first, stream(MIB, 22), MIB);
        driver.write(last, stream(1024, 23), 1024);

        // When : le driver est sollicité
        var composed = driver.compose(List.of(first, last), target);

        // Then : il décline, rien n'est écrit ni ouvert
        assertThat(composed).isFalse();
        assertThat(driver.exists(target)).isFalse();
        assertThat(admin.listMultipartUploads(request -> request.bucket(BUCKET)).uploads())
                .isEmpty();
    }
}
