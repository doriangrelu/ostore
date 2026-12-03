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

import io.github.doriangrelu.ostore.application.port.out.BucketRepository;
import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectMetadata;
import io.github.doriangrelu.ostore.it.scenario.ObjectLimitScenarios;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Limites d'un objet, avec une taille maximale abaissée ; indépendantes du SGBD, vérifiées sur PostgreSQL. */
class ObjectLimitPostgresIT extends PostgresIntegrationTest implements ObjectLimitScenarios {

    @Autowired
    private BucketRepository buckets;

    @Autowired
    private ObjectRepository storedObjects;

    @DynamicPropertySource
    static void lowerTheSizeLimit(DynamicPropertyRegistry registry) {
        registry.add("ostore.limits.max-object-size", () -> LIMIT + "B");
    }

    @Override
    public UUID objectStoredBeforeTheLimit(String bucket, long size) {
        var target = buckets.findByName(new BucketName(bucket)).orElseThrow();
        var content = new StoredObject.Content(
                new BlobLocation(target.driverId(), "legacy/" + UUID.randomUUID()),
                size,
                "d41d8cd98f00b204e9800998ecf8427e",
                StoredObject.DEFAULT_CONTENT_TYPE,
                target.storage().revision());
        return storedObjects
                .insert(StoredObject.create(target.id(), null, content, ObjectMetadata.EMPTY, null, Instant.now()))
                .id();
    }
}
