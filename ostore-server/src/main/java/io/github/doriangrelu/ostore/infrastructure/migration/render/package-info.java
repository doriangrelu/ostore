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
 * Commande {@code render-sql} du jar (ADR-0005) : rend hors ligne, sans connexion ni contexte Spring, le SQL des
 * migrations Flyway à appliquer à part par un DBA, placeholders résolus, avec les lignes de la table d'historique que
 * Flyway écrirait, pour que l'application démarre ensuite en validation ({@code ostore.database.migrate=false}).
 */
@NullMarked
package io.github.doriangrelu.ostore.infrastructure.migration.render;

import org.jspecify.annotations.NullMarked;
