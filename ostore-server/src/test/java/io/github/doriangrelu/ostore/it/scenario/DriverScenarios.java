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
package io.github.doriangrelu.ostore.it.scenario;

import static io.github.doriangrelu.ostore.it.support.IntegrationScenario.problemOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.DriverResponse;
import io.github.doriangrelu.ostore.contract.dto.LayoutResponse;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import org.junit.jupiter.api.Test;

/** Scénarios « drivers » (ADR-0019 §1) : instances décrites, sans secret, et stratégies de chemins disponibles. */
public interface DriverScenarios extends IntegrationScenario {

    @Test
    default void should_describe_each_configured_driver() {
        // Then : chaque instance porte la description de son type, sa stratégie et ses propriétés montrables
        var local = rest().driver("local");
        assertThat(local.description()).isNotBlank();
        assertThat(local.defaultLayout()).isEqualTo("date");
        assertThat(local.publicProperties()).containsExactly(entry("root", "target/it-storage"));
        assertThat(rest().drivers().drivers()).extracting(DriverResponse::id).contains("local", "archive");
    }

    @Test
    default void should_count_the_buckets_of_a_driver() {
        var before = rest().driver("archive").bucketCount();

        // When : un bucket est créé sur le driver « archive »
        rest().create(new CreateBucketRequest(uniqueBucketName(), "archive"));

        // Then : le détail du driver le compte
        assertThat(rest().driver("archive").bucketCount()).isEqualTo(before + 1);
    }

    @Test
    default void should_report_an_unknown_driver() {
        assertThat(problemOf(() -> rest().driver("missing")))
                .extracting(Problem::status, Problem::code)
                .containsExactly(404, "STORAGE_DRIVER_NOT_FOUND");
    }

    @Test
    default void should_list_the_path_layouts_with_their_description() {
        assertThat(rest().layouts().layouts()).extracting(LayoutResponse::name).contains("date", "hashed", "flat");
        assertThat(rest().layouts().layouts())
                .allSatisfy(layout -> assertThat(layout.description()).isNotBlank());
    }
}
