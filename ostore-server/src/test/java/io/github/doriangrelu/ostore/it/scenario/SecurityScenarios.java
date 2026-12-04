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
import static io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport.token;
import static io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport.tokenFromOtherRealm;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.doriangrelu.ostore.contract.constant.ApiPaths;
import io.github.doriangrelu.ostore.contract.dto.AccessRight;
import io.github.doriangrelu.ostore.contract.dto.ActorResponse;
import io.github.doriangrelu.ostore.contract.dto.CreateBucketRequest;
import io.github.doriangrelu.ostore.contract.dto.ExtendTransactionRequest;
import io.github.doriangrelu.ostore.contract.dto.OpenTransactionRequest;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario;
import io.github.doriangrelu.ostore.it.support.IntegrationScenario.Problem;
import io.github.doriangrelu.ostore.it.support.KeycloakContainerSupport;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * Authentification et droits de l'API (ADR-0008), sécurité active : jeton absent, jeton d'un autre émetteur, droits
 * de lecture, d'écriture et d'administration par route. Identiques en JWT et en jeton opaque ; les jetons viennent de
 * {@link KeycloakContainerSupport}.
 */
public interface SecurityScenarios extends IntegrationScenario {

    @Test
    default void should_refuse_a_call_without_token() {
        var response = rest().exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);

        // Then : 401, au format ProblemDetail, avec le défi Bearer standard
        assertRefused(response, 401, "UNAUTHENTICATED");
        assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    @Test
    default void should_refuse_a_token_from_another_issuer() {
        var response = rest(tokenFromOtherRealm()).exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);

        assertRefused(response, 401, "UNAUTHENTICATED");
    }

    @Test
    default void should_accept_a_valid_token_without_creating_a_session() {
        var response = rest(token("ostore-admin")).exchange(HttpMethod.GET, ApiPaths.BUCKETS, null);

        // Then : l'appel passe, sans session HTTP (appelant sans état)
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    default void should_serve_the_openapi_description_without_token() {
        assertThat(rest().exchange(HttpMethod.GET, "/v3/api-docs", null)
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
    }

    @Test
    default void should_let_a_reader_only_read() {
        var reader = token("ostore-reader");
        var bucket = adminBucket();
        var object = objects(token("ostore-admin")).create(bucket, "a.txt", "text/plain", HELLO);

        // Then : le lecteur liste, lit et interroge (HEAD) le contenu
        assertThat(rest(reader)
                        .exchange(HttpMethod.GET, ApiPaths.BUCKETS, null)
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
        assertThat(objects(reader).read(object.id())).isEqualTo(HELLO);
        assertThat(rest(reader)
                        .exchange(HttpMethod.HEAD, path(ApiPaths.OBJECT_CONTENT, object.id()), null)
                        .getStatusCode()
                        .value())
                .isEqualTo(200);

        // But : il ne crée ni bucket ni objet
        assertRefused(
                rest(reader).exchange(HttpMethod.POST, ApiPaths.BUCKETS, bucketJson(uniqueBucketName())),
                403,
                "ACCESS_DENIED");
        assertThat(problemOf(() -> objects(reader).create(bucket, "b.txt", "text/plain", HELLO)))
                .extracting(Problem::status, Problem::code)
                .containsExactly(403, "ACCESS_DENIED");
    }

    @Test
    default void should_let_a_writer_write_objects_but_not_buckets() {
        var writer = token("ostore-writer");
        var bucket = adminBucket();

        // When : l'écrivain dépose, remplace, supprime un objet, et valide une transaction
        var object = objects(writer).create(bucket, "a.txt", "text/plain", HELLO);
        objects(writer).replace(object.id(), "text/plain", "bonjour".getBytes(StandardCharsets.UTF_8));
        objects(writer).delete(object.id());
        var transaction = transactions(writer).open((Duration) null);
        transactions(writer).commit(transaction.id());

        // But : il ne gère ni les buckets ni les drivers
        assertRefused(
                rest(writer).exchange(HttpMethod.POST, ApiPaths.BUCKETS, bucketJson(uniqueBucketName())),
                403,
                "ACCESS_DENIED");
        assertRefused(
                rest(writer).exchange(HttpMethod.DELETE, ApiPaths.BUCKETS + "/" + bucket, null), 403, "ACCESS_DENIED");
        assertRefused(rest(writer).exchange(HttpMethod.GET, ApiPaths.DRIVERS, null), 403, "ACCESS_DENIED");
    }

    @Test
    default void should_record_who_acts_on_a_transaction() {
        var writer = token("ostore-writer");
        var admin = token("ostore-admin");

        // When : l'écrivain ouvre une transaction, l'administration la prolonge, l'écrivain la valide
        var reference = "actors-" + UUID.randomUUID();
        var opened = transactions(writer).open(new OpenTransactionRequest(null, reference));
        var extended = transactions(admin).extend(opened.id(), new ExtendTransactionRequest(Duration.ofMinutes(30)));
        var committed = transactions(writer).commit(opened.id());

        // Then : chaque acteur est tracé, par son sujet et son nom lisible ; personne n'a été refusé
        var writerActor = opened.openedBy();
        assertThat(writerActor).isNotNull();
        assertThat(writerActor.name()).isEqualTo("service-account-ostore-writer");
        assertThat(writerActor.sub()).isNotBlank().isNotEqualTo(writerActor.name());
        assertThat(opened.closedBy()).isNull();
        assertThat(extended.lastExtendedBy()).extracting(ActorResponse::name).isEqualTo("service-account-ostore-admin");
        assertThat(committed.openedBy()).isEqualTo(writerActor);
        assertThat(committed.lastExtendedBy()).isEqualTo(extended.lastExtendedBy());
        assertThat(committed.closedBy()).isEqualTo(writerActor);

        // And : la liste montre qui a ouvert
        var listed = transactions(admin)
                .list(null, reference, null, 10, null)
                .transactions()
                .getFirst();
        assertThat(listed.openedBy()).isEqualTo(writerActor);

        // And : un dépôt qui ouvre lui-même sa transaction trace aussi son auteur
        var pending = objects(writer).createPending(adminBucket(), "p.txt", HELLO, "PT10M");
        assertThat(transactions(admin).get(pending.transactionId()).openedBy()).isEqualTo(writerActor);
    }

    @Test
    default void should_reserve_operations_details_to_administrators() {
        var admin = token("ostore-admin");
        var bucket = adminBucket();
        var object = objects(admin).create(bucket, "a.txt", "text/plain", HELLO);
        var objectStorage = path(ApiPaths.OBJECT_STORAGE, object.id());
        var bucketStorage = ApiPaths.BUCKET_STORAGE.replace("{name}", bucket);

        // Then : chemins, endpoints et réglages de stockage ne sont montrés qu'à l'administration
        for (var client : new String[] {"ostore-reader", "ostore-writer"}) {
            var token = token(client);
            assertRefused(rest(token).exchange(HttpMethod.GET, objectStorage, null), 403, "ACCESS_DENIED");
            assertRefused(rest(token).exchange(HttpMethod.GET, bucketStorage, null), 403, "ACCESS_DENIED");
            assertRefused(rest(token).exchange(HttpMethod.GET, ApiPaths.LAYOUTS, null), 403, "ACCESS_DENIED");
        }
        assertThat(rest(admin)
                        .exchange(HttpMethod.GET, objectStorage, null)
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
        assertThat(rest(admin)
                        .exchange(HttpMethod.GET, bucketStorage, null)
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
        assertThat(rest(admin)
                        .exchange(HttpMethod.GET, ApiPaths.DRIVERS, null)
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
    }

    @Test
    default void should_deny_a_token_without_ostore_rights() {
        var nobody = token("ostore-nobody");

        assertRefused(rest(nobody).exchange(HttpMethod.GET, ApiPaths.BUCKETS, null), 403, "ACCESS_DENIED");

        // And : il peut toujours savoir qui il est, et qu'il n'a aucun droit
        var identity = rest(nobody).identity();
        assertThat(identity.securityEnabled()).isTrue();
        assertThat(identity.rights()).isEmpty();
    }

    @Test
    default void should_tell_who_is_calling() {
        var identity = rest(token("ostore-admin")).identity();

        assertThat(identity.name()).isEqualTo("service-account-ostore-admin");
        assertThat(identity.securityEnabled()).isTrue();
        assertThat(identity.rights()).containsExactlyInAnyOrder(AccessRight.READ, AccessRight.WRITE, AccessRight.ADMIN);
    }

    @Test
    default void should_deny_an_unmapped_api_route() {
        // Then : une route de l'API absente de la table des droits est refusée, même à l'administration
        assertRefused(
                rest(token("ostore-admin")).exchange(HttpMethod.GET, "/api/v1/unknown", null), 403, "ACCESS_DENIED");
    }

    @Test
    default void should_not_expose_a_logout_route() {
        // Then : pas de déconnexion Spring Security par défaut (redirection vers une page /login inexistante)
        var response = rest(token("ostore-admin")).exchange(HttpMethod.POST, "/logout", null);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
    }

    /** Contenu d'objet des scénarios. */
    byte[] HELLO = "hello".getBytes(StandardCharsets.UTF_8);

    /** Bucket créé par l'administration, au nom unique. */
    private String adminBucket() {
        var name = uniqueBucketName();
        rest(token("ostore-admin")).create(new CreateBucketRequest(name));
        return name;
    }

    private static String path(String template, UUID id) {
        return template.replace("{id}", id.toString());
    }

    private static String bucketJson(String name) {
        return "{\"name\":\"" + name + "\"}";
    }

    /** Refus au format ProblemDetail : statut HTTP et code métier. */
    private static void assertRefused(ResponseEntity<String> response, int status, String code) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).hasToString("application/problem+json");
        assertThat(response.getBody()).contains("\"code\":\"" + code + "\"");
    }
}
