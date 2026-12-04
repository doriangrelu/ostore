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
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.doriangrelu.ostore.contract.dto.StartUploadRequest;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.client.HttpServerErrorException;

/** Envois en plusieurs parties désactivés ({@code ostore.multipart.enabled=false}) : refusés, le dépôt simple reste. */
@TestPropertySource(properties = "ostore.multipart.enabled=false")
class MultipartDisabledPostgresIT extends PostgresIntegrationTest {

    @Test
    void should_refuse_uploads_in_parts_when_disabled() {
        var bucket = newBucket();

        // When : un envoi en plusieurs parties est démarré
        var error = catchThrowableOfType(HttpServerErrorException.class, () -> uploads()
                .start(bucket, new StartUploadRequest("big.bin", null, null)));

        // Then : 501, et le dépôt simple fonctionne toujours
        assertThat(error).isNotNull();
        assertThat(error.getResponseBodyAs(Problem.class))
                .extracting(Problem::status, Problem::code)
                .containsExactly(501, "MULTIPART_DISABLED");
        assertThat(objects()
                        .create(bucket, "small.bin", "text/plain", new byte[] {1})
                        .size())
                .isEqualTo(1);
    }
}
