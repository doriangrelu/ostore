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
package io.github.doriangrelu.ostore.domain.model;

import io.github.doriangrelu.ostore.domain.exception.InvalidPartNumberException;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Partie reçue d'un envoi (ADR-0010) : un blob ordinaire, écrit comme un dépôt simple.
 *
 * @param partNumber numéro, de {@value #MIN_NUMBER} à {@value #MAX_NUMBER}
 * @param blob emplacement du blob de la partie
 * @param size taille en octets
 * @param md5Hex empreinte MD5 hexadécimale du contenu (ETag de la partie)
 * @param createdAt date de réception, à la microseconde
 */
public record UploadPart(int partNumber, BlobLocation blob, long size, String md5Hex, Instant createdAt) {

    /** Premier numéro de partie. */
    public static final int MIN_NUMBER = 1;

    /** Dernier numéro de partie (limite de S3, ADR-0018). */
    public static final int MAX_NUMBER = 10_000;

    public UploadPart {
        checkNumber(partNumber);
        Objects.requireNonNull(blob, "blob");
        Objects.requireNonNull(md5Hex, "md5Hex");
        if (size < 0) {
            throw new IllegalArgumentException("size must be positive");
        }
        createdAt = Objects.requireNonNull(createdAt, "createdAt").truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Vérifie un numéro de partie, avant d'en recevoir le contenu.
     *
     * @throws InvalidPartNumberException s'il est hors de {@value #MIN_NUMBER}–{@value #MAX_NUMBER}
     */
    public static void checkNumber(int partNumber) {
        if (partNumber < MIN_NUMBER || partNumber > MAX_NUMBER) {
            throw new InvalidPartNumberException(partNumber, MIN_NUMBER, MAX_NUMBER);
        }
    }
}
