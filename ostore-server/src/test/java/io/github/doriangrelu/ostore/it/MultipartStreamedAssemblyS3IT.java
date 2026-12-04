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
package io.github.doriangrelu.ostore.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.doriangrelu.ostore.contract.dto.PartResponse;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import io.github.doriangrelu.ostore.it.support.S3MockStorage;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

/**
 * Assemblage en flux par le serveur (ADR-0010) : avec une taille minimale de partie de 1 Kio, les parties sont sous le
 * minimum de S3 (5 Mio), qui refuse alors d'assembler ({@code compose} renvoie {@code false}) ; le serveur relit les
 * parties une à une et les écrit à la suite dans le blob assemblé.
 */
@TestPropertySource(properties = "ostore.multipart.min-part-size=1KB")
class MultipartStreamedAssemblyS3IT extends PostgresIntegrationTest {

    private static final int PART_SIZE = 100 * 1024;
    private static final int PARTS = 6;
    private static final long SEED = 83;

    @DynamicPropertySource
    static void useS3Driver(DynamicPropertyRegistry registry) {
        S3MockStorage.useAsDefaultDriver(registry);
    }

    @Test
    void should_assemble_parts_too_small_for_s3_by_streaming_them() throws IOException {
        var whole = SyntheticContent.slice(SEED, 0, (long) (PARTS - 1) * PART_SIZE + 776);
        var upload = uploads().start(newBucket(), new StartUploadRequest("small-parts.bin", null, null));

        // Given : cinq parties de 100 Kio et une dernière de 777 octets, toutes sous le minimum de S3
        var parts = new ArrayList<PartResponse>();
        for (int number = 1; number <= PARTS; number++) {
            var from = (number - 1) * PART_SIZE;
            var to = Math.min(from + PART_SIZE, whole.length);
            parts.add(uploads().putPart(upload.uploadId(), number, Arrays.copyOfRange(whole, from, to)));
        }
        var partBlobs = storage().partBlobsOf(upload.uploadId());

        // When : l'envoi est finalisé
        var object = uploads().complete(upload.uploadId(), parts.toArray(PartResponse[]::new));

        // Then : le contenu assemblé est celui du fichier, en entier et sur une plage à cheval sur deux parties
        assertThat(object.size()).isEqualTo(whole.length);
        assertThat(object.etag()).endsWith("-" + PARTS);
        assertThat(objects().read(object.id())).isEqualTo(whole);
        var start = 2 * PART_SIZE - 10;
        var end = 2 * PART_SIZE + 9;
        try (var range = objects()
                .content(object.id(), "bytes=%d-%d".formatted(start, end))
                .getBody()
                .getInputStream()) {
            assertThat(range.readAllBytes()).isEqualTo(Arrays.copyOfRange(whole, start, end + 1));
        }

        // And : les blobs des parties sont purgés
        assertThat(partBlobs).hasSize(PARTS);
        await().atMost(Duration.ofSeconds(30))
                .until(() -> partBlobs.stream().noneMatch(blob -> storage().exists(blob)));
    }
}
