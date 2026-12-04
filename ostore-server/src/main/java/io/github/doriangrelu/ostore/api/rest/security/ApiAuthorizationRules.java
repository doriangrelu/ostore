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
package io.github.doriangrelu.ostore.api.rest.security;

import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.BUCKETS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.BUCKET_OBJECTS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.BUCKET_STORAGE;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.BUCKET_UPLOADS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.DRIVER;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.DRIVERS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.LAYOUTS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.ME;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.OBJECT;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.OBJECT_CONTENT;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.OBJECT_COPY;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.OBJECT_STORAGE;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.OBJECT_UPLOADS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.TRANSACTION;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.TRANSACTIONS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.TRANSACTION_COMMIT;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.TRANSACTION_EXTEND;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.TRANSACTION_OBJECTS;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.TRANSACTION_ROLLBACK;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.UPLOAD;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.UPLOAD_COMPLETE;
import static io.github.doriangrelu.ostore.contract.constant.ApiPaths.UPLOAD_PART;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.HEAD;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import io.github.doriangrelu.ostore.domain.model.AccessRight;
import java.util.function.Consumer;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.stereotype.Component;

/**
 * Droit requis par chaque route de l'API (ADR-0008 §3), d'après les chemins du contrat. Toute route de {@code /api}
 * absente de la table est refusée, même à l'administration. Les lectures couvrent {@code GET} et {@code HEAD}.
 *
 * <p>Un {@link Consumer} et non un {@code Customizer} : Spring Security appliquerait d'office un {@code Customizer},
 * même sécurité coupée.
 */
@Component
final class ApiAuthorizationRules
        implements Consumer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> {

    private static final String BUCKET = BUCKETS + "/{name}";

    @Override
    public void accept(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry routes) {
        routes.requestMatchers(GET, ME).authenticated();

        reads(routes, AccessRight.READ, BUCKETS, BUCKET, BUCKET_OBJECTS, OBJECT, OBJECT_CONTENT);
        reads(routes, AccessRight.READ, TRANSACTIONS, TRANSACTION, TRANSACTION_OBJECTS);
        reads(routes, AccessRight.ADMIN, BUCKET_STORAGE, DRIVERS, DRIVER, LAYOUTS, OBJECT_STORAGE);

        require(routes, AccessRight.WRITE, POST, BUCKET_OBJECTS, OBJECT_COPY);
        require(routes, AccessRight.WRITE, PUT, OBJECT_CONTENT);
        require(routes, AccessRight.WRITE, DELETE, OBJECT);
        // Envois en plusieurs parties : tout est écriture, lecture de l'état comprise (ADR-0010).
        reads(routes, AccessRight.WRITE, UPLOAD);
        require(routes, AccessRight.WRITE, POST, BUCKET_UPLOADS, OBJECT_UPLOADS, UPLOAD_COMPLETE);
        require(routes, AccessRight.WRITE, PUT, UPLOAD_PART);
        require(routes, AccessRight.WRITE, DELETE, UPLOAD);
        require(
                routes,
                AccessRight.WRITE,
                POST,
                TRANSACTIONS,
                TRANSACTION_COMMIT,
                TRANSACTION_ROLLBACK,
                TRANSACTION_EXTEND);

        require(routes, AccessRight.ADMIN, POST, BUCKETS);
        require(routes, AccessRight.ADMIN, DELETE, BUCKET);
        require(routes, AccessRight.ADMIN, PUT, BUCKET_STORAGE);

        routes.requestMatchers("/api/**").denyAll();
    }

    private static void reads(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry routes,
            AccessRight right,
            String... paths) {
        require(routes, right, GET, paths);
        require(routes, right, HEAD, paths);
    }

    private static void require(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry routes,
            AccessRight right,
            HttpMethod method,
            String... paths) {
        routes.requestMatchers(method, paths).hasAuthority(right.authority());
    }
}
