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
package io.github.doriangrelu.ostore.domain.exception;

/** Une partie autre que la dernière de la liste finale est plus petite que la taille minimale. */
public final class PartTooSmallException extends DomainException {

    public PartTooSmallException(int partNumber, long size, long minSize) {
        super("Part %d has %d bytes, at least %d are required for every part but the last"
                .formatted(partNumber, size, minSize));
    }
}
