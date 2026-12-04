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

import io.github.doriangrelu.ostore.domain.model.vo.UploadPolicy;
import io.github.doriangrelu.ostore.infrastructure.properties.MultipartProperties;
import io.github.doriangrelu.ostore.infrastructure.properties.TransactionProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Réglages des envois en plusieurs parties (ADR-0010), vérifiés au démarrage : la transaction interne d'un envoi ne
 * peut durer plus que la durée maximale d'une transaction.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({MultipartProperties.class, TransactionProperties.class})
class MultipartConfiguration {

    @Bean
    UploadPolicy uploadPolicy(MultipartProperties multipart, TransactionProperties transactions) {
        if (multipart.defaultTtl().compareTo(transactions.maxTtl()) > 0) {
            throw new IllegalStateException(
                    "ostore.multipart.default-ttl (%s) must not exceed ostore.transactions.max-ttl (%s)"
                            .formatted(multipart.defaultTtl(), transactions.maxTtl()));
        }
        return new UploadPolicy(
                multipart.enabled(),
                multipart.defaultTtl(),
                multipart.minPartSize().toBytes());
    }
}
