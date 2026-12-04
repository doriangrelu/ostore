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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Séquence paresseuse des parties à assembler : chaque partie ouverte coûte une lecture au stockage (un GET sur S3),
 * le nombre de parties ouvertes est donc la règle à tenir.
 */
class LazySequenceTest {

    @Test
    void should_read_the_streams_in_order_opening_each_only_when_the_previous_one_is_exhausted() throws IOException {
        var parts = new Parts(3);

        try (var sequence = LazySequence.of(parts.iterator())) {
            assertThat(sequence.readAllBytes()).containsExactly(0, 0, 1, 1, 2, 2);
        }

        assertThat(parts.opened).hasSize(3);
        assertThat(parts.opened).allMatch(part -> part.closed);
        assertThat(parts.maxOpenAtOnce).isEqualTo(1);
    }

    @Test
    void should_close_only_the_stream_being_read_without_opening_the_remaining_ones() throws IOException {
        var parts = new Parts(1000);

        try (var sequence = LazySequence.of(parts.iterator())) {
            // Lecture interrompue (échec de l'écriture de la cible) au milieu de la deuxième partie
            assertThat(sequence.readNBytes(3)).containsExactly(0, 0, 1);
        }

        assertThat(parts.opened).hasSize(2);
        assertThat(parts.opened).allMatch(part -> part.closed);
    }

    /** Parties de deux octets, ouvertes à la demande par l'itérateur, qui retient lesquelles l'ont été. */
    private static final class Parts {

        private final int count;
        private final List<Part> opened = new ArrayList<>();
        private int maxOpenAtOnce;

        Parts(int count) {
            this.count = count;
        }

        Iterator<InputStream> iterator() {
            return IntStream.range(0, count).<InputStream>mapToObj(this::open).iterator();
        }

        private Part open(int index) {
            var part = new Part((byte) index);
            opened.add(part);
            maxOpenAtOnce = Math.max(maxOpenAtOnce, (int)
                    opened.stream().filter(open -> !open.closed).count());
            return part;
        }
    }

    private static final class Part extends ByteArrayInputStream {

        private boolean closed;

        Part(byte value) {
            super(new byte[] {value, value});
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
