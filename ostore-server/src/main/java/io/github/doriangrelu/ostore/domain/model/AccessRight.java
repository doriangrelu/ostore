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
package io.github.doriangrelu.ostore.domain.model;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Droit d'un appelant sur le magasin (ADR-0008 §3), dans l'ordre d'inclusion : l'administration inclut l'écriture,
 * qui inclut la lecture. Source unique des noms d'autorité partagés par la vérification des jetons et les règles des
 * routes.
 */
public enum AccessRight {
    READ,
    WRITE,
    ADMIN;

    private static final String AUTHORITY_PREFIX = "RIGHT_";

    /** Nom de l'autorité accordée à un appelant qui a ce droit. */
    public String authority() {
        return AUTHORITY_PREFIX + name();
    }

    /** Ce droit et ceux qu'il inclut. */
    public Set<AccessRight> withImplied() {
        return EnumSet.range(READ, this);
    }

    /** Droit d'une autorité, s'il s'agit d'une autorité de droit. */
    public static Optional<AccessRight> fromAuthority(String authority) {
        return Arrays.stream(values())
                .filter(right -> right.authority().equals(authority))
                .findFirst();
    }
}
