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

import io.github.doriangrelu.ostore.contract.dto.PartResponse;
import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.driver.spi.testing.SyntheticContent;
import io.github.doriangrelu.ostore.it.scenario.MultipartScenarios;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.InputStreamResource;

class MultipartPostgresIT extends PostgresIntegrationTest implements MultipartScenarios {

    private static final long BYTES_PER_MIB = 1024L * 1024;
    private static final long TOTAL = 600 * BYTES_PER_MIB;
    private static final long PART_SIZE = 16 * BYTES_PER_MIB;
    private static final long BIG_SEED = 77;

    /**
     * Preuve de charge légère d'ADR-0010 : plusieurs centaines de Mio envoyés en parties parallèles, assemblés et
     * relus avec un tas JVM plus petit que le fichier (voir {@code -Xmx} des TI dans le POM parent). Client et
     * serveur partagent ce tas : tout chargement du contenu entier en mémoire (600 Mio) ferait échouer le test. Les parties
     * (8 fils x 16 Mio) tiendraient dans le tas : le test ne prouve pas qu'une partie n'est jamais tamponnée, seulement
     * que le contenu n'est jamais tenu en entier, ni à l'envoi, ni à l'assemblage, ni à la relecture.
     */
    @Test
    void should_upload_hundreds_of_megabytes_in_parallel_parts_with_bounded_memory() throws Exception {
        assertThat(Runtime.getRuntime().maxMemory()).isLessThan(600 * BYTES_PER_MIB);
        var bucket = newBucket();
        var upload = uploads().start(bucket, new StartUploadRequest("huge.bin", null, null));

        // When : 38 parties (37 de 16 Mio, une de 8 Mio) sont envoyées en flux par 8 fils, chacune lue à sa position
        var sends = new ArrayList<Callable<PartResponse>>();
        for (long start = 0, number = 1; start < TOTAL; start += PART_SIZE, number++) {
            var partStart = start;
            var partNumber = (int) number;
            var size = Math.min(PART_SIZE, TOTAL - start);
            sends.add(() -> uploads()
                    .putPart(
                            upload.uploadId(),
                            partNumber,
                            size,
                            new InputStreamResource(SyntheticContent.stream(partStart, size, BIG_SEED))));
        }
        List<PartResponse> parts;
        try (var executor = Executors.newFixedThreadPool(8)) {
            parts = executor.invokeAll(sends).stream()
                    .map(MultipartPostgresIT::result)
                    .sorted(Comparator.comparingInt(PartResponse::partNumber))
                    .toList();
        }
        var object = uploads().complete(upload.uploadId(), parts.toArray(PartResponse[]::new));

        // Then : l'objet assemblé a la taille du contenu et se relit à l'identique, en entier et par plage
        assertThat(parts).hasSize(38);
        assertThat(object.size()).isEqualTo(TOTAL);
        assertThat(object.etag()).endsWith("-38");
        var content = objects().content(object.id(), null);
        assertThat(SyntheticContent.sha256(content.getBody().getInputStream()))
                .isEqualTo(SyntheticContent.sha256(TOTAL, BIG_SEED));
        assertSliceAcrossPartBoundary(object.id());
    }

    private static PartResponse result(Future<PartResponse> sent) {
        try {
            return sent.get();
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException("A part upload failed", e);
        }
    }

    private void assertSliceAcrossPartBoundary(UUID id) throws IOException {
        var start = PART_SIZE - BYTES_PER_MIB / 2;
        var end = PART_SIZE + BYTES_PER_MIB / 2 - 1;
        try (var range = objects()
                .content(id, "bytes=%d-%d".formatted(start, end))
                .getBody()
                .getInputStream()) {
            assertThat(range.readAllBytes()).isEqualTo(SyntheticContent.slice(BIG_SEED, start, end));
        }
    }
}
