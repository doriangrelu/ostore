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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

/**
 * Fermeture d'un téléchargement (ADR-0018 §4). Exception à ADR-0011 : l'effet (la connexion abandonnée au lieu
 * d'être vidée) n'est pas observable à travers le réseau ; il est vérifié sur un vrai flux de réponse du SDK.
 */
class AbortOnEarlyCloseInputStreamTest {

    private final AtomicBoolean aborted = new AtomicBoolean();

    @Test
    void should_abort_the_connection_when_closed_before_the_end() throws IOException {
        try (var download = download(new byte[1024])) {
            assertThat(download.read()).isZero();
        }

        assertThat(aborted).isTrue();
    }

    @Test
    void should_release_the_connection_when_read_to_the_end() throws IOException {
        try (var download = download(new byte[1024])) {
            assertThat(download.readAllBytes()).hasSize(1024);
        }

        assertThat(aborted).isFalse();
    }

    private AbortOnEarlyCloseInputStream download(byte[] content) {
        var body = AbortableInputStream.create(new ByteArrayInputStream(content), () -> aborted.set(true));
        return new AbortOnEarlyCloseInputStream(
                new ResponseInputStream<>(GetObjectResponse.builder().build(), body));
    }
}
