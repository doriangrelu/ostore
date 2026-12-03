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
package io.github.doriangrelu.ostore.infrastructure.security;

import io.github.doriangrelu.ostore.domain.model.AccessRight;
import io.github.doriangrelu.ostore.infrastructure.properties.SecurityProperties.Authorities;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Droits d'un appelant tirés d'un claim de son jeton (ADR-0008 §3), même règle en JWT et en introspection.
 *
 * <p>Le claim est désigné par un chemin à points ({@code scope}, {@code realm_access.roles}) ; sa valeur est une liste
 * séparée par des espaces ou un tableau. Un claim absent ou d'une autre forme ne donne aucun droit.
 */
public final class ClaimRights {

    private final List<String> path;

    private final Map<String, AccessRight> rightsByValue;

    public ClaimRights(Authorities authorities) {
        this.path = List.of(authorities.claim().split("\\."));
        this.rightsByValue = Map.of(
                authorities.read(), AccessRight.READ,
                authorities.write(), AccessRight.WRITE,
                authorities.admin(), AccessRight.ADMIN);
    }

    /** Droits accordés par ces claims, droits inclus compris. */
    public Set<AccessRight> rightsOf(Map<String, ?> claims) {
        var rights = EnumSet.noneOf(AccessRight.class);
        valuesOf(claims).stream()
                .map(rightsByValue::get)
                .filter(Objects::nonNull)
                .forEach(right -> rights.addAll(right.withImplied()));
        return rights;
    }

    /** Autorités Spring Security de ces droits. */
    public Collection<GrantedAuthority> authoritiesOf(Map<String, ?> claims) {
        return rightsOf(claims).stream()
                .<GrantedAuthority>map(right -> new SimpleGrantedAuthority(right.authority()))
                .toList();
    }

    private List<String> valuesOf(Map<String, ?> claims) {
        Object current = claims;
        for (var segment : path) {
            if (!(current instanceof Map<?, ?> map)) {
                return List.of();
            }
            current = map.get(segment);
        }

        return switch (current) {
            case String values -> List.of(values.trim().split("\\s+"));
            case Collection<?> values ->
                values.stream()
                        .filter(String.class::isInstance)
                        .map(String.class::cast)
                        .toList();
            case null, default -> List.of();
        };
    }
}
