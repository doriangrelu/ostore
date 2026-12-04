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
package io.github.doriangrelu.ostore.it.support;

import java.net.URI;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Stockage S3 des TI (Adobe S3Mock), configuré comme driver par défaut {@code remote} : les mêmes scénarios tournent
 * sur S3, pour montrer que le comportement d'OStore ne dépend pas du support. Un conteneur par JVM de test.
 */
public final class S3MockStorage {

    /** Bucket S3 qui reçoit les blobs. */
    public static final String BLOB_BUCKET = "ostore-blobs";

    /** Identifiants distincts, pour vérifier qu'aucune de leurs valeurs n'est exposée (S3Mock les accepte tous). */
    public static final String ACCESS_KEY = "it-access-key-value";

    public static final String SECRET_KEY = "it-secret-key-value";

    private static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:5.2.3").withExposedPorts(9090);

    private S3MockStorage() {}

    /** Démarre S3Mock si besoin, crée le bucket des blobs et en fait le driver par défaut. */
    public static synchronized void useAsDefaultDriver(DynamicPropertyRegistry registry) {
        if (!S3.isRunning()) {
            S3.start();
            createBlobBucket();
        }
        registry.add("ostore.storage.default-driver", () -> "remote");
        registry.add("ostore.storage.drivers.remote.type", () -> "s3");
        registry.add("ostore.storage.drivers.remote.properties.bucket", () -> BLOB_BUCKET);
        registry.add("ostore.storage.drivers.remote.properties.endpoint", S3MockStorage::endpoint);
        registry.add("ostore.storage.drivers.remote.properties.path-style", () -> "true");
        registry.add("ostore.storage.drivers.remote.properties.access-key", () -> ACCESS_KEY);
        registry.add("ostore.storage.drivers.remote.properties.secret-key", () -> SECRET_KEY);
    }

    private static String endpoint() {
        return "http://%s:%d".formatted(S3.getHost(), S3.getMappedPort(9090));
    }

    private static void createBlobBucket() {
        try (var admin = S3Client.builder()
                .endpointOverride(URI.create(endpoint()))
                .forcePathStyle(true)
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            admin.createBucket(request -> request.bucket(BLOB_BUCKET));
        }
    }
}
