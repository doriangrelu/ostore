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
package io.github.doriangrelu.ostore.application.port.out;

import java.util.Map;

/**
 * Instance de driver configurée, décrite sans ses secrets (ADR-0019 §1).
 *
 * @param id identifiant de l'instance ({@code ostore.storage.drivers.<id>})
 * @param type type de driver (ex. {@code filesystem}, {@code s3})
 * @param description ce que fait ce type de driver
 * @param layout stratégie de chemins de l'instance
 * @param publicProperties propriétés montrables, déclarées par le driver
 */
public record DriverInstance(
        String id, String type, String description, String layout, Map<String, String> publicProperties) {}
