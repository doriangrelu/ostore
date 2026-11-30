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

import io.github.doriangrelu.ostore.application.command.CreateObjectCommand;
import io.github.doriangrelu.ostore.application.command.TransactionMode;
import io.github.doriangrelu.ostore.application.port.in.ObjectUseCases;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectMetadata;
import io.github.doriangrelu.ostore.it.scenario.OrphanPurgeScenarios;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import java.io.ByteArrayInputStream;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Purge des orphelins, délai raccourci ; indépendante du SGBD, vérifiée sur PostgreSQL. Exception à ADR-0011 : un
 * arrêt du serveur entre l'écriture d'un blob et l'enregistrement de son objet ne se provoque pas par l'API ; il est
 * simulé en appelant le cas d'usage dans une transaction SQL du test, annulée à la fin.
 */
class OrphanPurgePostgresIT extends PostgresIntegrationTest implements OrphanPurgeScenarios {

    @Autowired
    private ObjectUseCases objectUseCases;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @DynamicPropertySource
    static void shortenOrphanDelay(DynamicPropertyRegistry registry) {
        registry.add("ostore.purge.orphan-delay", () -> "PT" + ORPHAN_SECONDS + "S");
    }

    @Override
    public BlobLocation storeThenStopBeforeCommit(String bucket, byte[] content) {
        var command = new CreateObjectCommand(
                new BucketName(bucket),
                null,
                content.length,
                "text/plain",
                ObjectMetadata.EMPTY,
                TransactionMode.NONE,
                new ByteArrayInputStream(content));
        var stored = new TransactionTemplate(transactionManager).execute(status -> {
            status.setRollbackOnly();
            return objectUseCases.create(command);
        });
        return Objects.requireNonNull(stored).blob();
    }
}
