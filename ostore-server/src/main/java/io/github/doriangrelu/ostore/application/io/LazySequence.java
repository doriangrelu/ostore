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
package io.github.doriangrelu.ostore.application.io;

import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import org.jspecify.annotations.Nullable;

/**
 * Flux qui lit des flux à la suite, chacun ouvert seulement quand le précédent est épuisé (et fermé alors) : assembler
 * des milliers de parties ne tient jamais plus d'un flux ouvert.
 *
 * <p>Contrairement à {@link java.io.SequenceInputStream}, dont la fermeture ouvre chaque flux restant pour le fermer,
 * la fermeture ne ferme que le flux en cours : les parties restantes ne sont jamais ouvertes (sur S3, une lecture
 * chacune).
 */
public final class LazySequence extends InputStream {

    private final Iterator<? extends InputStream> streams;
    private @Nullable InputStream current;
    private boolean closed;

    private LazySequence(Iterator<? extends InputStream> streams) {
        this.streams = streams;
    }

    /**
     * @param streams flux à lire dans l'ordre, ouverts par l'itérateur à la demande (ex. {@code stream().map(…)})
     * @return flux concaténé ; le fermer ferme le flux en cours, sans ouvrir ceux qui restent
     */
    public static InputStream of(Iterator<? extends InputStream> streams) {
        return new LazySequence(streams);
    }

    @Override
    public int read() throws IOException {
        for (var stream = currentStream(); stream != null; stream = nextStream()) {
            int read = stream.read();
            if (read != -1) {
                return read;
            }
        }
        return -1;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        for (var stream = currentStream(); stream != null; stream = nextStream()) {
            int read = stream.read(buffer, offset, length);
            if (read > 0) {
                return read;
            }
        }
        return -1;
    }

    @Override
    public void close() throws IOException {
        closed = true;
        var open = current;
        current = null;
        if (open != null) {
            open.close();
        }
    }

    /** Flux en cours, ouvert à la première lecture ; {@code null} une fois tous lus ou la séquence fermée. */
    private @Nullable InputStream currentStream() throws IOException {
        if (closed) {
            throw new IOException("Stream closed");
        }
        return current != null ? current : open();
    }

    /** Ferme le flux épuisé et ouvre le suivant. */
    private @Nullable InputStream nextStream() throws IOException {
        var exhausted = current;
        current = null;
        if (exhausted != null) {
            exhausted.close();
        }
        return open();
    }

    private @Nullable InputStream open() {
        current = streams.hasNext() ? streams.next() : null;
        return current;
    }
}
