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

import java.nio.file.Path;
import java.util.Objects;

/**
 * Envoi en plusieurs parties du driver S3 (ADR-0018 §2) : au-delà du seuil, le contenu est envoyé par parties,
 * lues une à une dans le flux, donc à mémoire bornée et sans la limite de 5 Gio d'un envoi unique.
 *
 * @param thresholdBytes taille au-delà de laquelle l'envoi se fait en plusieurs parties, 5 Gio au plus (limite d'un
 *     envoi unique)
 * @param partSizeBytes taille d'une partie, de 5 Mio à 5 Gio (limites de S3)
 * @param stagingDirectory répertoire des fichiers temporaires des parties ({@link StagedPart})
 */
public record S3Multipart(long thresholdBytes, long partSizeBytes, Path stagingDirectory) {

    /** Taille minimale d'une partie, sauf la dernière (S3). */
    public static final long MIN_PART_SIZE = 5L * 1024 * 1024;

    /** Taille maximale d'une partie, et d'un envoi unique (S3). */
    public static final long MAX_PART_SIZE = 5L * 1024 * 1024 * 1024;

    /** Nombre maximal de parties d'un envoi (S3). */
    public static final int MAX_PARTS = 10_000;

    public S3Multipart {
        if (partSizeBytes < MIN_PART_SIZE || partSizeBytes > MAX_PART_SIZE) {
            throw new IllegalArgumentException("part size must be between 5 MiB and 5 GiB, got " + partSizeBytes);
        }
        if (thresholdBytes < 0 || thresholdBytes > MAX_PART_SIZE) {
            throw new IllegalArgumentException(
                    "multipart threshold must be between 0 and 5 GiB, got " + thresholdBytes);
        }
        Objects.requireNonNull(stagingDirectory, "stagingDirectory");
    }

    /** Indique si un contenu de cette taille s'envoie en plusieurs parties. */
    public boolean appliesTo(long size) {
        return size > thresholdBytes;
    }

    /** Taille des parties d'un contenu : celle configurée, agrandie s'il le faut pour tenir en 10 000 parties. */
    public long partSizeFor(long size) {
        return Math.max(partSizeBytes, Math.ceilDiv(size, MAX_PARTS));
    }
}
