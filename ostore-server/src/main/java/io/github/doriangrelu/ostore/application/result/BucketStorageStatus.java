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

import io.github.doriangrelu.ostore.domain.model.Bucket;
import org.jspecify.annotations.Nullable;

/**
 * Bucket, avec ses réglages de stockage, et sa dernière migration.
 *
 * @param bucket bucket et réglages actuels
 * @param migration dernier changement et sa progression ; {@code null} si les réglages n'ont jamais changé
 */
public record BucketStorageStatus(Bucket bucket, @Nullable BucketMigration migration) {}
