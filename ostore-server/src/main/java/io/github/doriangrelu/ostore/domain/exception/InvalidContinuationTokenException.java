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

/** Le jeton de continuation d'une liste n'est pas une position valide (il n'a pas été émis par OStore). */
public final class InvalidContinuationTokenException extends DomainException {

    private static final int MAX_ECHOED_LENGTH = 64;

    public InvalidContinuationTokenException(String token) {
        super("Invalid continuation token '%s'"
                .formatted(token.length() > MAX_ECHOED_LENGTH ? token.substring(0, MAX_ECHOED_LENGTH) + "…" : token));
    }
}
