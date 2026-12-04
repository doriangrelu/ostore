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
package io.github.doriangrelu.ostore.domain.model.vo;

import java.util.Objects;

/**
 * Qui a agi sur une transaction (ADR-0008 §5) : trace, jamais un contrôle d'accès.
 *
 * @param sub sujet du jeton de l'appelant, l'identité qui fait foi
 * @param name nom lisible au moment de l'action ; le sujet s'il n'y en a pas
 */
public record Actor(String sub, String name) {

    /** Longueur maximale enregistrée ; au-delà, la valeur est tronquée (une trace ne bloque jamais une action). */
    public static final int MAX_LENGTH = 255;

    public Actor {
        Objects.requireNonNull(sub, "sub");
        if (sub.isBlank()) {
            throw new IllegalArgumentException("blank actor subject");
        }
        sub = truncate(sub);
        name = Objects.requireNonNull(name, "name").isBlank() ? sub : truncate(name);
    }

    private static String truncate(String value) {
        return value.length() > MAX_LENGTH ? value.substring(0, MAX_LENGTH) : value;
    }
}
