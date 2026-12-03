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
package io.github.doriangrelu.ostore.infrastructure.persistence.adapter;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.core.TypeInformation;
import org.springframework.data.jdbc.core.convert.JdbcConverter;
import org.springframework.data.jdbc.core.mapping.JdbcValue;

/**
 * Conversion des valeurs pour le SQL écrit à la main, comme Spring Data le fait pour les entités : UUID en
 * {@code RAW(16)} sur Oracle, dates en UTC.
 */
final class JdbcValues {

    private JdbcValues() {}

    /** Valeur prête pour JDBC ; une valeur typée par le convertisseur ({@link JdbcValue}) est déballée. */
    static @Nullable Object write(JdbcConverter converter, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        var written = converter.writeValue(value, TypeInformation.OBJECT);
        return written instanceof JdbcValue jdbcValue ? jdbcValue.getValue() : written;
    }

    /** UUID lu en base ({@code UUID} sur PostgreSQL, octets sur Oracle). */
    static UUID readUuid(JdbcConverter converter, Object value) {
        return (UUID) converter.readValue(value, TypeInformation.of(UUID.class));
    }
}
