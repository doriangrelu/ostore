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
package io.github.doriangrelu.ostore.api.rest.controller;

import static io.github.doriangrelu.ostore.api.rest.mapper.IdentityDtoMapper.toIdentityResponse;

import io.github.doriangrelu.ostore.contract.api.IdentityApi;
import io.github.doriangrelu.ostore.contract.dto.IdentityResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;

/** Identité et droits de l'appelant (ADR-0008 §3). */
@RestController
public class IdentityController implements IdentityApi {

    @Override
    public IdentityResponse me() {
        return toIdentityResponse(SecurityContextHolder.getContext().getAuthentication());
    }
}
