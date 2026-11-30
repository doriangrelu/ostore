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

import java.io.FilterInputStream;
import java.io.IOException;
import software.amazon.awssdk.core.ResponseInputStream;

/**
 * Contenu d'un objet S3 en cours de téléchargement. Fermé avant la fin (client qui coupe, lecture d'en-tête), il
 * <b>abandonne</b> la connexion : sinon le client HTTP du SDK lirait tout le reste de l'objet pour pouvoir
 * réutiliser la connexion, soit des Go transférés pour rien. Lu jusqu'au bout, il la rend au pool.
 */
final class AbortOnEarlyCloseInputStream extends FilterInputStream {

    private final ResponseInputStream<?> response;
    private volatile boolean exhausted;

    AbortOnEarlyCloseInputStream(ResponseInputStream<?> response) {
        super(response);
        this.response = response;
    }

    @Override
    public int read() throws IOException {
        return track(super.read());
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        return track(super.read(buffer, offset, length));
    }

    @Override
    public void close() throws IOException {
        try {
            if (!exhausted) {
                response.abort();
            }
        } finally {
            super.close();
        }
    }

    private int track(int result) {
        if (result < 0) {
            exhausted = true;
        }
        return result;
    }
}
