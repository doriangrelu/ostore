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

import io.github.doriangrelu.ostore.domain.model.StoredObject;
import org.jspecify.annotations.Nullable;

/**
 * Emplacement du blob d'un objet, pour le diagnostic (ADR-0019 §1).
 *
 * @param object objet, avec son blob (driver, chemin) et la révision sous laquelle il a été écrit
 * @param driverType type de l'instance de driver qui range le blob
 * @param address adresse du blob sur le support, {@code null} si le driver ne sait pas la donner
 * @param bucketRevision révision actuelle des réglages de stockage du bucket
 */
public record ObjectLocation(
        StoredObject object, String driverType, @Nullable String address, long bucketRevision) {}
