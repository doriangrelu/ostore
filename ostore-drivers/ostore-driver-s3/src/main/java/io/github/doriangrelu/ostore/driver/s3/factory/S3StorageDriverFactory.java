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
package io.github.doriangrelu.ostore.driver.s3.factory;

import io.github.doriangrelu.ostore.driver.s3.S3Multipart;
import io.github.doriangrelu.ostore.driver.s3.S3StorageDriver;
import io.github.doriangrelu.ostore.driver.spi.StorageDriver;
import io.github.doriangrelu.ostore.driver.spi.StorageDriverFactory;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Fabrique du driver {@code s3}.
 *
 * <table>
 *   <caption>Propriétés</caption>
 *   <tr><th>Propriété</th><th>Rôle</th></tr>
 *   <tr><td>{@code bucket}</td><td>bucket S3 des blobs (obligatoire)</td></tr>
 *   <tr><td>{@code prefix}</td><td>préfixe des clés (défaut : aucun)</td></tr>
 *   <tr><td>{@code region}</td><td>région (défaut : {@code us-east-1})</td></tr>
 *   <tr><td>{@code endpoint}</td><td>URL d'un service compatible S3 (défaut : AWS)</td></tr>
 *   <tr><td>{@code path-style}</td><td>adressage path-style, requis par la plupart des services compatibles</td></tr>
 *   <tr><td>{@code access-key}, {@code secret-key}</td><td>identifiants statiques (défaut : chaîne AWS standard)</td></tr>
 *   <tr><td>{@code multipart-threshold-mb}</td><td>taille (Mio) au-delà de laquelle un blob est envoyé en
 *       plusieurs parties (défaut : 64)</td></tr>
 *   <tr><td>{@code part-size-mb}</td><td>taille (Mio) d'une partie, de 5 à 5120 (défaut : 64)</td></tr>
 *   <tr><td>{@code staging-directory}</td><td>répertoire des fichiers temporaires des parties (défaut :
 *       {@code java.io.tmpdir})</td></tr>
 *   <tr><td>{@code max-connections}</td><td>connexions HTTP simultanées vers S3 (défaut : 50)</td></tr>
 *   <tr><td>{@code connection-acquisition-timeout}</td><td>attente maximale d'une connexion libre, ISO-8601
 *       (défaut : {@code PT10S})</td></tr>
 *   <tr><td>{@code connection-timeout}, {@code socket-timeout}</td><td>délais d'établissement et de lecture,
 *       ISO-8601 (défaut : {@code PT2S}, {@code PT30S})</td></tr>
 * </table>
 *
 * <p>Un téléchargement tient une connexion le temps du transfert vers le client : le nombre de connexions borne les
 * transferts simultanés vers ce driver, et une requête qui attend plus que le délai d'acquisition échoue.
 *
 * <p><b>Prérequis d'exploitation</b> : le bucket porte une règle de cycle de vie
 * {@code AbortIncompleteMultipartUpload} (par exemple après un jour). Elle supprime les envois en plusieurs parties
 * que le driver n'a pas pu abandonner lui-même (S3 injoignable au moment de l'échec), qui resteraient facturés.
 *
 * <p>Les checksums ne sont calculés que lorsque S3 les exige : les checksums systématiques des SDK récents
 * ne sont pas supportés par tous les services compatibles.
 */
public final class S3StorageDriverFactory implements StorageDriverFactory {

    public static final String TYPE = "s3";

    private static final long MIB = 1024L * 1024;

    /** Propriétés montrables : jamais {@code access-key} ni {@code secret-key} (ADR-0019 §1). */
    private static final List<String> PUBLIC_PROPERTIES =
            List.of("endpoint", "region", "bucket", "prefix", "path-style", "multipart-threshold-mb", "part-size-mb");

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String description() {
        return "Stores each blob as an object in an S3-compatible bucket (AWS, MinIO, Ceph…); large blobs use native"
                + " multipart uploads and copies stay inside the backend.";
    }

    @Override
    public Map<String, String> publicProperties(Map<String, String> properties) {
        var shown =
                new LinkedHashMap<>(StorageDriverFactory.shown(properties, PUBLIC_PROPERTIES.toArray(String[]::new)));
        // Une adresse peut porter des identifiants (user:pass@host) : jamais montrés.
        shown.computeIfPresent("endpoint", (name, endpoint) -> StorageDriverFactory.withoutUserInfo(endpoint));
        return shown;
    }

    @Override
    public StorageDriver create(String id, Map<String, String> properties) {
        var bucket = Optional.ofNullable(properties.get("bucket"))
                .filter(value -> !value.isBlank())
                .orElseThrow(() ->
                        new IllegalArgumentException("Driver '%s' (s3): property 'bucket' is required".formatted(id)));
        var settings = new Settings(id, properties);
        var builder = S3Client.builder()
                .region(Region.of(properties.getOrDefault("region", "us-east-1")))
                .forcePathStyle(Boolean.parseBoolean(properties.getOrDefault("path-style", "false")))
                .credentialsProvider(credentials(properties))
                .httpClientBuilder(httpClient(settings))
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED);
        Optional.ofNullable(properties.get("endpoint")).map(URI::create).ifPresent(builder::endpointOverride);
        return new S3StorageDriver(
                id, builder.build(), bucket, properties.getOrDefault("prefix", ""), multipart(settings));
    }

    private static S3Multipart multipart(Settings settings) {
        var threshold = settings.mebibytes("multipart-threshold-mb", 64);
        var partSize = settings.mebibytes("part-size-mb", 64);
        var staging = Path.of(settings.text("staging-directory", System.getProperty("java.io.tmpdir")));
        return settings.check(() -> new S3Multipart(threshold, partSize, staging));
    }

    private static ApacheHttpClient.Builder httpClient(Settings settings) {
        return ApacheHttpClient.builder()
                .maxConnections(settings.integer("max-connections", 50))
                .connectionAcquisitionTimeout(settings.duration("connection-acquisition-timeout", "PT10S"))
                .connectionTimeout(settings.duration("connection-timeout", "PT2S"))
                .socketTimeout(settings.duration("socket-timeout", "PT30S"));
    }

    /** Lecture des propriétés d'une instance : une valeur invalide est signalée avec le driver et la propriété. */
    private record Settings(String id, Map<String, String> properties) {

        String text(String name, String defaultValue) {
            return properties.getOrDefault(name, defaultValue);
        }

        long mebibytes(String name, long defaultValue) {
            var value = properties.get(name);
            return check(
                    name, value, () -> Math.multiplyExact(value == null ? defaultValue : Long.parseLong(value), MIB));
        }

        int integer(String name, int defaultValue) {
            var value = properties.get(name);
            return check(name, value, () -> value == null ? defaultValue : Integer.parseInt(value));
        }

        Duration duration(String name, String defaultValue) {
            var value = properties.getOrDefault(name, defaultValue);
            return check(name, value, () -> Duration.parse(value));
        }

        <T> T check(Supplier<T> settings) {
            try {
                return settings.get();
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Driver '%s' (s3): %s".formatted(id, e.getMessage()), e);
            }
        }

        private <T> T check(String name, @Nullable String value, Supplier<T> parsing) {
            try {
                return parsing.get();
            } catch (RuntimeException e) {
                throw new IllegalArgumentException(
                        "Driver '%s' (s3): invalid property '%s' = '%s'".formatted(id, name, value), e);
            }
        }
    }

    private static AwsCredentialsProvider credentials(Map<String, String> properties) {
        var accessKey = properties.get("access-key");
        var secretKey = properties.get("secret-key");
        return accessKey != null && secretKey != null
                ? StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey))
                : DefaultCredentialsProvider.builder().build();
    }
}
