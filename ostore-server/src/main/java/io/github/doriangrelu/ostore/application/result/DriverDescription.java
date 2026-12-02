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
package io.github.doriangrelu.ostore.application.result;

import java.util.Map;

/**
 * Instance de driver décrite pour la page Drivers et la création d'un bucket (ADR-0019 §1).
 *
 * @param id identifiant de l'instance
 * @param type type de driver
 * @param isDefault vrai pour l'instance attribuée aux buckets créés sans driver
 * @param description ce que fait ce type de driver
 * @param defaultLayout stratégie de chemins de l'instance
 * @param publicProperties propriétés montrables, jamais de secret
 * @param bucketCount nombre de buckets stockés par cette instance
 */
public record DriverDescription(
        String id,
        String type,
        boolean isDefault,
        String description,
        String defaultLayout,
        Map<String, String> publicProperties,
        long bucketCount) {}
