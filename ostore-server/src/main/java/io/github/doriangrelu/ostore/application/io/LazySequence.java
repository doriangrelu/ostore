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

import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.Enumeration;
import java.util.Iterator;

/**
 * Flux qui lit des flux à la suite, chacun ouvert seulement quand le précédent est épuisé (et fermé alors) : assembler
 * des milliers de parties ne tient jamais plus d'un flux ouvert.
 */
public final class LazySequence {

    private LazySequence() {}

    /**
     * @param streams flux à lire dans l'ordre, ouverts par l'itérateur à la demande (ex. {@code stream().map(…)})
     * @return flux concaténé ; le fermer ferme le flux en cours et ceux qui restent
     */
    public static SequenceInputStream of(Iterator<? extends InputStream> streams) {
        return new SequenceInputStream(new Enumeration<InputStream>() {
            @Override
            public boolean hasMoreElements() {
                return streams.hasNext();
            }

            @Override
            public InputStream nextElement() {
                return streams.next();
            }
        });
    }
}
