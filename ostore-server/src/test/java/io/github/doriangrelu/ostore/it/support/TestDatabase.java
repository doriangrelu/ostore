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
package io.github.doriangrelu.ostore.it.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Base de test vide, propre à un scénario : une base PostgreSQL ou un compte Oracle, dans un conteneur partagé.
 *
 * @param jdbcUrl URL JDBC
 * @param username compte, propriétaire du schéma
 * @param password mot de passe du compte
 */
public record TestDatabase(String jdbcUrl, String username, String password) {

    /** Source de données sur ce compte, une connexion par appel. */
    public DriverManagerDataSource dataSource() {
        return new DriverManagerDataSource(jdbcUrl, username, password);
    }

    /** Requêtes SQL sur ce compte. */
    public JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource());
    }
}
