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
package io.github.doriangrelu.ostore.it;

import io.github.doriangrelu.ostore.it.scenario.GraceDelayScenarios;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Délai de grâce de la purge, raccourci ; indépendant du SGBD, vérifié sur PostgreSQL. */
class GraceDelayPostgresIT extends PostgresIntegrationTest implements GraceDelayScenarios {

    @DynamicPropertySource
    static void shortenGraceDelay(DynamicPropertyRegistry registry) {
        registry.add("ostore.purge.delay", () -> "PT" + GRACE_SECONDS + "S");
    }
}
