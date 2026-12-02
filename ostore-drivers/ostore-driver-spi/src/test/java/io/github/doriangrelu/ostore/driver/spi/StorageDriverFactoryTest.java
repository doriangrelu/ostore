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
package io.github.doriangrelu.ostore.driver.spi;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Propriétés montrables d'une instance (ADR-0019 §1) : liste blanche, ordre donné, valeurs renseignées. */
class StorageDriverFactoryTest {

    @Test
    void should_show_only_the_named_and_filled_properties_in_the_given_order() {
        var properties = new LinkedHashMap<String, String>();
        properties.put("secret-key", "s3cr3t");
        properties.put("region", "eu-west-3");
        properties.put("prefix", " ");
        properties.put("bucket", "blobs");

        assertThat(StorageDriverFactory.shown(properties, "bucket", "prefix", "region", "endpoint"))
                .containsExactly(Map.entry("bucket", "blobs"), Map.entry("region", "eu-west-3"));
    }

    @Test
    void should_strip_the_user_information_of_an_endpoint() {
        assertThat(StorageDriverFactory.withoutUserInfo("https://user:pass@minio.local:9000/path"))
                .isEqualTo("https://minio.local:9000/path");
        assertThat(StorageDriverFactory.withoutUserInfo("http://minio:9000")).isEqualTo("http://minio:9000");
        assertThat(StorageDriverFactory.withoutUserInfo("not a uri")).isEqualTo("not a uri");
    }
}
