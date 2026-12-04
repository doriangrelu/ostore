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
package io.github.doriangrelu.ostore.infrastructure.persistence.entity;

import io.github.doriangrelu.ostore.domain.model.vo.Actor;
import org.jspecify.annotations.Nullable;

/**
 * Colonnes {@code <préfixe>SUB} et {@code <préfixe>NAME} d'un acteur de transaction, intégrées à
 * {@link TransactionEntity} : toutes deux vides quand il n'y a pas d'acteur.
 */
public record ActorColumns(String sub, String name) {

    static @Nullable ActorColumns of(@Nullable Actor actor) {
        return actor == null ? null : new ActorColumns(actor.sub(), actor.name());
    }

    static @Nullable Actor toDomain(@Nullable ActorColumns columns) {
        return columns == null ? null : new Actor(columns.sub(), columns.name());
    }
}
