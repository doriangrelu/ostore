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

import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.contract.dto.AccessRight;
import io.github.doriangrelu.ostore.contract.dto.ExtendTransactionRequest;
import io.github.doriangrelu.ostore.it.support.PostgresIntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** Sécurité coupée ({@code ostore.security.enabled=false}) : l'API reste ouverte, comme avant M5 (ADR-0008). */
class SecurityDisabledPostgresIT extends PostgresIntegrationTest {

    @Test
    void should_stay_open_when_security_is_disabled() {
        var name = uniqueBucketName();

        // When : un appel sans jeton crée puis liste des buckets
        var created = rest().exchange(HttpMethod.POST, ApiPaths.BUCKETS, "{\"name\":\"" + name + "\"}");
        var listed = rest().exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);

        // Then : aucun refus, et aucun mot de passe généré par Spring Security
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        assertThat(listed.getStatusCode().value()).isEqualTo(200);
        assertThat(listed.getBody()).contains(name);
    }

    @Test
    void should_grant_every_right_when_security_is_disabled() {
        var identity = rest().identity();

        assertThat(identity.securityEnabled()).isFalse();
        assertThat(identity.name()).isEqualTo("anonymous");
        assertThat(identity.rights()).containsExactlyInAnyOrder(AccessRight.READ, AccessRight.WRITE, AccessRight.ADMIN);
    }

    @Test
    void should_record_no_actor_when_security_is_disabled() {
        // When : une transaction est ouverte, prolongée et validée sans jeton
        var opened = transactions().open((Duration) null);
        transactions().extend(opened.id(), new ExtendTransactionRequest(Duration.ofMinutes(30)));
        var committed = transactions().commit(opened.id());

        // Then : aucun acteur, et aucun refus
        assertThat(committed.openedBy()).isNull();
        assertThat(committed.lastExtendedBy()).isNull();
        assertThat(committed.closedBy()).isNull();
    }
}
