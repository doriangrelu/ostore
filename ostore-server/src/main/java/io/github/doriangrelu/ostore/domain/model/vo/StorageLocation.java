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
package io.github.doriangrelu.ostore.domain.model.vo;

import io.github.doriangrelu.ostore.domain.exception.InvalidStorageSettingsException;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Emplacement relatif des nouveaux blobs d'un bucket dans son instance de driver (ADR-0019 §2) : sous-dossier sous
 * la racine (filesystem), préfixe sous le préfixe S3. Vide = à la racine.
 *
 * <p>Segments {@code [a-z0-9._-]} séparés par {@code /}, ni {@code .} ni {@code ..}, 255 caractères au plus : aucun
 * chemin absolu ni remontée, l'emplacement reste sous la racine de l'instance.
 *
 * @param value emplacement, vide pour la racine
 */
public record StorageLocation(String value) {

    /** Racine de l'instance. */
    public static final StorageLocation ROOT = new StorageLocation("");

    public static final int MAX_LENGTH = 255;

    private static final Pattern SEGMENTS = Pattern.compile("[a-z0-9._-]+(/[a-z0-9._-]+)*");

    public StorageLocation {
        Objects.requireNonNull(value, "value");
        if (!value.isEmpty() && !isValid(value)) {
            throw new InvalidStorageSettingsException(
                    "location must be relative, made of [a-z0-9._-] segments separated by '/', without '.' or '..',"
                            + " %d characters at most: '%s'".formatted(MAX_LENGTH, value));
        }
    }

    /** Emplacement saisi ; {@code null} ou vide = racine. */
    public static StorageLocation of(@Nullable String value) {
        return value == null || value.isEmpty() ? ROOT : new StorageLocation(value);
    }

    /** Chemin d'un blob à cet emplacement. */
    public String resolve(String path) {
        return value.isEmpty() ? path : value + "/" + path;
    }

    private static boolean isValid(String value) {
        if (value.length() > MAX_LENGTH || !SEGMENTS.matcher(value).matches()) {
            return false;
        }
        for (var segment : value.split("/")) {
            if (segment.equals(".") || segment.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
