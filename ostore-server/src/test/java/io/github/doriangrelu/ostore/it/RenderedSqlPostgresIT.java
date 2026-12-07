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

import io.github.doriangrelu.ostore.infrastructure.properties.DatabaseProperties;
import io.github.doriangrelu.ostore.it.scenario.RenderedSqlScenarios;
import io.github.doriangrelu.ostore.it.support.TestDatabase;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** SQL rendu sur PostgreSQL : une base par appel à {@link #emptyDatabase()}, dans un conteneur partagé. */
class RenderedSqlPostgresIT implements RenderedSqlScenarios {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    private static final AtomicInteger DATABASES = new AtomicInteger();

    @BeforeAll
    static void startDatabaseServer() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabaseServer() {
        POSTGRES.stop();
    }

    @Override
    public TestDatabase emptyDatabase() {
        var name = "ostore_rendered_" + DATABASES.incrementAndGet();
        new JdbcTemplate(new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()))
                .execute("CREATE DATABASE " + name);
        var jdbcUrl = "jdbc:postgresql://%s:%d/%s".formatted(POSTGRES.getHost(), POSTGRES.getFirstMappedPort(), name);
        return new TestDatabase(jdbcUrl, POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    @Override
    public DatabaseProperties deployment() {
        return new DatabaseProperties(null, null, true, null);
    }

    @Override
    public List<String> renderArguments() {
        return List.of("--vendor", "postgresql");
    }

    @Override
    public List<String> applicationProperties() {
        return List.of();
    }

    @Override
    public List<String> catalogQueries() {
        return List.of("SELECT conrelid::regclass::text, conname, contype, pg_get_constraintdef(oid) FROM pg_constraint"
                + " WHERE connamespace = current_schema()::regnamespace");
    }

    @Override
    public String historyTable() {
        return "ost_schema_history";
    }
}
