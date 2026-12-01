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
 * Console d'administration d'OStore (ADR-0017) : SPA Svelte embarquée, servie sous {@code /console} quand
 * {@code ostore.console.enabled} vaut {@code true}. Le module ne contient aucune logique métier : la console n'est
 * qu'une cliente de l'API publique.
 */
@NullMarked
package io.github.doriangrelu.ostore.console;

import org.jspecify.annotations.NullMarked;
