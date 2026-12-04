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
package io.github.doriangrelu.ostore.it.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.doriangrelu.ostore.contract.dto.CompleteUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.CompletedPart;
import io.github.doriangrelu.ostore.contract.dto.CopyObjectRequest;
import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.contract.dto.StorageMigration;
import io.github.doriangrelu.ostore.contract.dto.UpdateBucketStorageRequest;
import io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Copie par le serveur, en flux, quand le driver ne sait pas copier lui-même (ADR-0018 §3) : à exécuter avec un
 * driver sans copie native (ni assemblage natif). Un objet assemblé (ETag multipart, qui n'est pas le MD5 de son
 * contenu) se copie et se migre comme les autres.
 */
public interface StreamedCopyScenarios extends IntegrationScenario {

    byte[] REPORT = SyntheticContent.slice(9, 0, 4999);

    @Test
    default void should_copy_by_streaming_when_the_driver_cannot_copy_natively() {
        var original = objects().create(newBucket(), "report.csv", "text/csv", REPORT, "owner=finance");

        // When : l'objet est copié dans un autre bucket
        var copy = objects().copy(original.id(), new CopyObjectRequest(newBucket(), null));

        // Then : le serveur a relu et réécrit le contenu, à l'identique
        assertThat(copy.etag()).isEqualTo(original.etag());
        assertThat(copy.size()).isEqualTo(REPORT.length);
        assertThat(copy.metadata()).isEqualTo(Map.of("owner", "finance"));
        assertThat(objects().read(copy.id())).isEqualTo(REPORT);
    }

    @Test
    default void should_copy_an_assembled_object_by_streaming() {
        var original = assembled(newBucket());

        // When : l'objet assemblé est copié dans un autre bucket
        var copy = objects().copy(original, new CopyObjectRequest(newBucket(), null));

        // Then : le contenu est relu et réécrit à l'identique, l'ETag multipart est repris
        assertThat(copy.etag()).isEqualTo(objects().metadata(original).etag()).endsWith("-1");
        assertThat(objects().read(copy.id())).isEqualTo(REPORT);
    }

    @Test
    default void should_migrate_an_assembled_object_by_streaming() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var id = assembled(name);
        var etag = objects().metadata(id).etag();

        // When : les réglages du bucket changent avec une migration complète
        rest().updateStorage(name, new UpdateBucketStorageRequest("flat", "migrated", StorageMigration.FULL));

        // Then : le blob est déplacé, contenu et ETag intacts, sans échec
        await().atMost(Duration.ofSeconds(30))
                .until(() -> storage().blobOf(id).path().startsWith("migrated/"));
        assertThat(objects().read(id)).isEqualTo(REPORT);
        assertThat(objects().metadata(id).etag()).isEqualTo(etag);
        assertThat(rest().storageStatus(name).migration().failed()).isZero();
    }

    /** Objet assemblé d'une seule partie : son ETag ({@code md5(md5)-1}) n'est pas le MD5 de son contenu. */
    private UUID assembled(String bucket) {
        var upload = uploads().start(bucket, new StartUploadRequest("report.csv", "text/csv", null));
        var part = uploads().putPart(upload.uploadId(), 1, REPORT);
        return uploads()
                .complete(upload.uploadId(), new CompleteUploadRequest(List.of(new CompletedPart(1, part.etag()))))
                .id();
    }
}
