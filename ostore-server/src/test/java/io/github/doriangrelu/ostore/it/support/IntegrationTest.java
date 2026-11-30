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

import io.github.doriangrelu.ostore.application.port.in.ObjectUseCases;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.it.client.OStoreRestClient;
import io.github.doriangrelu.ostore.it.client.ObjectRestClient;
import io.github.doriangrelu.ostore.it.client.TransactionRestClient;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Application OStore complète démarrée sur un port aléatoire, appelée par de vrais clients HTTP.
 *
 * <p>Le contexte Spring et les conteneurs sont partagés entre toutes les classes d'un même SGBD. Les blobs
 * vont dans {@code target/it-storage} ; la purge et l'expiration des transactions tournent toutes les 500 ms pour être observables.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "ostore.storage.drivers.local.properties.root=target/it-storage",
            "ostore.purge.interval=PT0.5S",
            "ostore.purge.delay=PT0S",
            "ostore.transactions.expiration-interval=PT0.5S"
        })
abstract class IntegrationTest implements IntegrationScenario {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectRepository objectRepository;

    @Autowired
    private StorageDrivers drivers;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectUseCases objectUseCases;

    @Override
    public OStoreRestClient rest() {
        return new OStoreRestClient(baseUrl());
    }

    @Override
    public ObjectRestClient objects() {
        return new ObjectRestClient(baseUrl());
    }

    @Override
    public TransactionRestClient transactions() {
        return new TransactionRestClient(baseUrl());
    }

    @Override
    public StorageProbe storage() {
        return new StorageProbe(objectRepository, drivers);
    }

    @Override
    public UncommittedStaging stageWithoutCommitting(UUID objectId, UUID transactionId, byte[] content) {
        return UncommittedStaging.start(
                new TransactionTemplate(transactionManager), objectUseCases, objectId, transactionId, content);
    }

    private String baseUrl() {
        // Adresse IPv4 explicite : le serveur n'écoute que sur 127.0.0.1, et « localhost » peut se résoudre en ::1.
        return "http://127.0.0.1:" + port;
    }
}
