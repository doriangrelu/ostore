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
package io.github.doriangrelu.ostore.it.scenario;

import static io.github.doriangrelu.ostore.it.support.IntegrationScenario.problemOf;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.contract.dto.BucketStorageRequest;
import io.github.doriangrelu.ostore.contract.dto.BucketStorageResponse;
import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.StorageMigration;
import io.github.doriangrelu.ostore.contract.dto.UpdateBucketStorageRequest;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Réglages de stockage d'un bucket (ADR-0019 §2, §3 mode {@code NEW_BLOBS_ONLY}). */
public interface BucketStorageScenarios extends IntegrationScenario {

    byte[] CONTENT = "settings".getBytes(StandardCharsets.UTF_8);

    @Test
    default void should_follow_the_layout_of_its_driver_by_default() {
        var bucket = rest().create(new CreateBucketRequest(uniqueBucketName()));

        assertThat(bucket.storage())
                .extracting(
                        BucketStorageResponse::layout,
                        BucketStorageResponse::layoutFromDriver,
                        BucketStorageResponse::location,
                        BucketStorageResponse::revision)
                .containsExactly("date", true, "", 0L);
    }

    @Test
    default void should_write_new_blobs_with_the_layout_and_location_of_the_bucket() {
        // Given : un bucket rangé à plat, dans un sous-dossier de l'instance « archive »
        var bucket = rest().create(new CreateBucketRequest(
                uniqueBucketName(), "archive", new BucketStorageRequest("flat", "tenants/acme")));
        assertThat(bucket.storage())
                .extracting(BucketStorageResponse::layout, BucketStorageResponse::layoutFromDriver)
                .containsExactly("flat", false);

        // When : un objet y est déposé
        var object = objects().create(bucket.name(), "a.txt", "text/plain", CONTENT);

        // Then : son blob est à ce chemin, et il se relit
        var blob = storage().blobOf(object.id());
        assertThat(blob.driverId()).isEqualTo("archive");
        assertThat(blob.path()).matches("tenants/acme/[0-9a-f-]{36}");
        assertThat(objects().read(object.id())).isEqualTo(CONTENT);
    }

    @Test
    default void should_apply_new_settings_to_new_blobs_only() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));
        var before = objects().create(name, "before.txt", "text/plain", CONTENT);
        var oldPath = storage().blobOf(before.id()).path();

        // When : les réglages changent, sans migration
        var updated = rest().updateStorage(
                        name, new UpdateBucketStorageRequest("hashed", "v2", StorageMigration.NEW_BLOBS_ONLY));

        // Then : la révision avance ; l'ancien blob reste en place et lisible, le nouveau suit les réglages
        assertThat(updated.storage())
                .extracting(
                        BucketStorageResponse::layout, BucketStorageResponse::location, BucketStorageResponse::revision)
                .containsExactly("hashed", "v2", 1L);
        assertThat(storage().blobOf(before.id()).path()).isEqualTo(oldPath);
        assertThat(objects().read(before.id())).isEqualTo(CONTENT);
        var after = objects().create(name, "after.txt", "text/plain", CONTENT);
        assertThat(storage().blobOf(after.id()).path()).matches("v2/[0-9a-f]{2}/[0-9a-f]{2}/[0-9a-f-]{36}");
        assertThat(rest().get(name).storage().revision()).isEqualTo(1L);
    }

    @Test
    default void should_keep_the_revision_when_the_settings_do_not_change() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name, null, new BucketStorageRequest("flat", "x")));

        var same = rest().updateStorage(name, new UpdateBucketStorageRequest("flat", "x", null));

        assertThat(same.storage().revision()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"../escape", "/absolute", "a/../b", "a//b", "UPPER", "with space", "a/./b", "trailing/"})
    default void should_refuse_a_location_outside_the_driver_root(String location) {
        var request = new CreateBucketRequest(uniqueBucketName(), null, new BucketStorageRequest(null, location));

        assertThat(problemOf(() -> rest().create(request)))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "INVALID_STORAGE_SETTINGS");
    }

    @Test
    default void should_refuse_an_unknown_layout() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name));

        assertThat(problemOf(() -> rest().updateStorage(name, new UpdateBucketStorageRequest("spiral", "", null))))
                .extracting(Problem::status, Problem::code)
                .containsExactly(400, "INVALID_STORAGE_SETTINGS");
        assertThat(rest().get(name).storage().revision()).isZero();
    }

    @Test
    default void should_go_back_to_the_settings_of_the_driver() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name, null, new BucketStorageRequest("flat", "custom/place")));

        // When : stratégie et emplacement sont vidés
        var reset = rest().updateStorage(name, new UpdateBucketStorageRequest(null, "", null));

        // Then : le bucket suit de nouveau son driver, à sa racine
        assertThat(reset.storage())
                .extracting(
                        BucketStorageResponse::layout,
                        BucketStorageResponse::layoutFromDriver,
                        BucketStorageResponse::location,
                        BucketStorageResponse::revision)
                .containsExactly("date", true, "", 1L);
        assertThat(rest().get(name).storage().location()).isEmpty();
    }

    @Test
    default void should_change_the_location_only() {
        var name = uniqueBucketName();
        rest().create(new CreateBucketRequest(name, null, new BucketStorageRequest("hashed", "first")));

        var moved = rest().updateStorage(name, new UpdateBucketStorageRequest("hashed", "second", null));

        assertThat(moved.storage())
                .extracting(
                        BucketStorageResponse::layout, BucketStorageResponse::location, BucketStorageResponse::revision)
                .containsExactly("hashed", "second", 1L);
    }
}
