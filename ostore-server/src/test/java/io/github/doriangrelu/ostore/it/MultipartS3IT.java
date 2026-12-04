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

import io.github.doriangrelu.ostore.it.scenario.MultipartScenarios;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import io.github.doriangrelu.ostore.it.support.S3MockStorage;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Les mêmes scénarios « envoi en plusieurs parties », avec le driver {@code s3} comme stockage par défaut : les parties
 * sont assemblées par S3 lui-même ({@code UploadPartCopy}, ADR-0018).
 */
class MultipartS3IT extends PostgresIntegrationTest implements MultipartScenarios {

    @DynamicPropertySource
    static void useS3Driver(DynamicPropertyRegistry registry) {
        S3MockStorage.useAsDefaultDriver(registry);
    }
}
