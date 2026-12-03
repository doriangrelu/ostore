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
package io.github.doriangrelu.ostore.api.rest.handler;

import io.github.doriangrelu.ostore.contract.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Refus de sécurité au format {@code ProblemDetail} (ADR-0008). Sans restriction de package : les refus des filtres
 * de sécurité arrivent sans contrôleur.
 */
@RestControllerAdvice
class SecurityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityExceptionHandler.class);

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handle(AuthenticationException exception) {
        LOG.debug("Unauthenticated call: {}", exception.getMessage());
        return respond(ErrorCode.UNAUTHENTICATED, "Authentication required: send a valid bearer token");
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handle(AccessDeniedException exception) {
        LOG.debug("Access denied: {}", exception.getMessage());
        return respond(ErrorCode.ACCESS_DENIED, "Access denied: the token lacks the right for this operation");
    }

    private static ResponseEntity<ProblemDetail> respond(ErrorCode code, String detail) {
        return ResponseEntity.status(code.httpStatus()).body(RestExceptionHandler.problem(code, detail));
    }
}
