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
package io.github.doriangrelu.ostore.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.domain.model.vo.UploadPolicy;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Réglages des envois en plusieurs parties, vérifiés au démarrage (ADR-0010). */
class MultipartConfigurationTest {

    private final ApplicationContextRunner context =
            new ApplicationContextRunner().withUserConfiguration(MultipartConfiguration.class);

    @Test
    void should_apply_the_default_settings() {
        context.run(started -> assertThat(started.getBean(UploadPolicy.class))
                .isEqualTo(new UploadPolicy(true, Duration.ofHours(24), 5L * 1024 * 1024)));
    }

    @Test
    void should_refuse_to_start_when_the_upload_ttl_exceeds_the_maximum_transaction_ttl() {
        context.withPropertyValues("ostore.multipart.default-ttl=P2D").run(started -> assertThat(started)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("ostore.multipart.default-ttl")
                .hasMessageContaining("ostore.transactions.max-ttl"));
    }
}
