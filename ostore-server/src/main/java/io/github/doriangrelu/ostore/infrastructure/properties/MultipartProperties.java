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
package io.github.doriangrelu.ostore.infrastructure.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Envois en plusieurs parties, préfixe {@code ostore.multipart} (ADR-0010).
 *
 * @param enabled envois en plusieurs parties acceptés ; sinon {@code 501 MULTIPART_DISABLED}
 * @param defaultTtl durée de la transaction interne d'un envoi sans en-tête transactionnel, au plus
 *     {@code ostore.transactions.max-ttl}
 * @param minPartSize taille minimale de chaque partie sauf la dernière (unités binaires : {@code 5MB} = 5 Mio)
 */
@ConfigurationProperties("ostore.multipart")
public record MultipartProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("PT24H") Duration defaultTtl,
        @DefaultValue("5MB") DataSize minPartSize) {}
