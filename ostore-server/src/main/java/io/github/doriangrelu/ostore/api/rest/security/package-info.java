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
/**
 * Sécurité de l'API côté REST (ADR-0008) : droit requis par route, refus {@code 401} et {@code 403} au format
 * {@code ProblemDetail} avec le défi {@code WWW-Authenticate} standard. La chaîne de sécurité est configurée dans
 * l'infrastructure.
 */
@NullMarked
package io.github.doriangrelu.ostore.api.rest.security;

import org.jspecify.annotations.NullMarked;
