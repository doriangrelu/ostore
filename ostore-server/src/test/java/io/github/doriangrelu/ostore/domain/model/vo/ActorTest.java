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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Acteur d'une transaction : bornes des valeurs enregistrées. */
class ActorTest {

    @Test
    void should_refuse_a_blank_subject() {
        assertThatThrownBy(() -> new Actor(" ", "name")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void should_use_the_subject_as_name_when_the_name_is_blank() {
        assertThat(new Actor("abc", " ").name()).isEqualTo("abc");
    }

    @Test
    void should_truncate_values_longer_than_the_columns() {
        var actor = new Actor("s".repeat(300), "n".repeat(300));

        assertThat(actor.sub()).hasSize(Actor.MAX_LENGTH);
        assertThat(actor.name()).hasSize(Actor.MAX_LENGTH);
    }
}
