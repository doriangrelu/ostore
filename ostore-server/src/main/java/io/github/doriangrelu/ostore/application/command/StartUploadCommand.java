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
package io.github.doriangrelu.ostore.application.command;

import io.github.doriangrelu.ostore.domain.model.vo.BucketName;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectMetadata;
import io.github.doriangrelu.ostore.domain.model.vo.ObjectName;
import org.jspecify.annotations.Nullable;

/**
 * Démarrage d'un envoi en plusieurs parties d'un nouvel objet.
 *
 * @param bucket bucket cible
 * @param name nom libre, optionnel
 * @param contentType type MIME, {@code null} = {@code application/octet-stream}
 * @param metadata métadonnées utilisateur
 * @param transaction mode transactionnel ; sans en-tête, l'envoi a sa propre transaction, validée à la finalisation
 */
public record StartUploadCommand(
        BucketName bucket,
        @Nullable ObjectName name,
        @Nullable String contentType,
        ObjectMetadata metadata,
        TransactionMode transaction) {}
