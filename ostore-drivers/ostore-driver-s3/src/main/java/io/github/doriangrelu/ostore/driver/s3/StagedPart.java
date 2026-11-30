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

import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.System.Logger.Level;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Une partie d'un envoi en plusieurs parties, copiée du flux dans un fichier temporaire (ADR-0018 §2) : le SDK peut
 * la relire pour réessayer après un incident passager, ce qu'un flux lu une seule fois interdit, et la mémoire
 * reste bornée. Le fichier est supprimé à la fermeture.
 */
final class StagedPart implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(StagedPart.class.getName());

    private final Path file;

    private StagedPart(Path file) {
        this.file = file;
    }

    /**
     * Copie les {@code length} octets suivants du contenu dans un fichier temporaire du répertoire donné.
     *
     * @throws StorageException si le contenu s'arrête avant {@code length} octets, ou si la copie échoue
     */
    static StagedPart copy(InputStream content, long length, Path directory) {
        Path file;
        try {
            Files.createDirectories(directory);
            file = Files.createTempFile(directory, "ostore-part-", ".tmp");
        } catch (IOException e) {
            throw new StorageException("Unable to stage a part in " + directory, e);
        }
        var part = new StagedPart(file);
        try (var out = Files.newOutputStream(file)) {
            var copied = new PartInputStream(content, length).transferTo(out);
            if (copied < length) {
                throw new StorageException("Content ended after %d of %d bytes of a part".formatted(copied, length));
            }
            return part;
        } catch (IOException e) {
            part.close();
            throw new StorageException("Unable to stage a part in " + directory, e);
        } catch (RuntimeException e) {
            part.close();
            throw e;
        }
    }

    /** Fichier de la partie, relisible autant de fois que nécessaire. */
    Path file() {
        return file;
    }

    /** Supprime le fichier ; un échec est tracé sans masquer l'issue de l'envoi. */
    @Override
    public void close() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | UncheckedIOException e) {
            LOG.log(Level.WARNING, "Unable to delete staged part " + file, e);
        }
    }
}
