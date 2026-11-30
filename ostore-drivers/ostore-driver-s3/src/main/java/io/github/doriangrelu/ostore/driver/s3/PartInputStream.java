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

import java.io.IOException;
import java.io.InputStream;

/**
 * Une partie d'un envoi en plusieurs parties : lit au plus {@code length} octets du contenu, sans jamais lire au-delà
 * ni le fermer, pour que la partie suivante reprenne exactement où celle-ci s'arrête.
 */
final class PartInputStream extends InputStream {

    private final InputStream content;
    private long remaining;

    PartInputStream(InputStream content, long length) {
        this.content = content;
        this.remaining = length;
    }

    @Override
    public int read() throws IOException {
        if (remaining <= 0) {
            return -1;
        }
        int value = content.read();
        if (value >= 0) {
            remaining--;
        }
        return value;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (remaining <= 0) {
            return -1;
        }
        int read = content.read(buffer, offset, (int) Math.min(length, remaining));
        if (read > 0) {
            remaining -= read;
        }
        return read;
    }

    /** Le contenu appartient à l'appelant du driver : la partie ne le ferme pas. */
    @Override
    public void close() {
        // Rien à libérer : la partie ne possède pas le flux.
    }
}
