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
package io.github.doriangrelu.ostore.contract.error;

/**
 * Codes d'erreur métier de l'API REST.
 *
 * <p>Chaque réponse d'erreur est un {@code ProblemDetail} (RFC 9457) dont la propriété {@value #PROPERTY}
 * contient le nom de l'une de ces constantes : un client peut réagir au code sans analyser le message.
 */
public enum ErrorCode {
    INVALID_BUCKET_NAME(400),
    INVALID_OBJECT_NAME(400),
    INVALID_METADATA(400),
    /** Type de contenu trop long pour être enregistré (255 caractères au plus). */
    INVALID_CONTENT_TYPE(400),
    /** Durée de vie de transaction nulle, négative, mal formée ou au-delà du maximum. */
    INVALID_TTL(400),
    /** {@code X-OStore-Transaction-Id} et {@code X-OStore-Pending-Ttl} envoyés ensemble. */
    CONFLICTING_TRANSACTION_HEADERS(400),
    /** Le jeton de continuation n'a pas été émis par OStore. */
    INVALID_CONTINUATION_TOKEN(400),
    /** Le nombre d'octets reçus diffère du {@code Content-Length} annoncé ; rien n'est enregistré. */
    CONTENT_LENGTH_MISMATCH(400),
    /** Le driver demandé pour un nouveau bucket n'est pas configuré (voir {@code GET /api/v1/drivers}). */
    UNKNOWN_STORAGE_DRIVER(400),
    /** Stratégie de chemins inconnue ou emplacement hors des règles (relatif, sans {@code ..}). */
    INVALID_STORAGE_SETTINGS(400),
    /** Numéro de partie hors de 1 à 10 000 ; refusé avant de recevoir le contenu. */
    INVALID_PART_NUMBER(400),
    /** Liste finale des parties vide, non croissante, ou citant une partie non reçue ou un autre ETag. */
    INVALID_PART_LIST(400),
    /** Une partie autre que la dernière de la liste finale est plus petite que la taille minimale. */
    PART_TOO_SMALL(400),
    /** Jeton absent, invalide, expiré ou d'un émetteur inconnu (sécurité active, ADR-0008). */
    UNAUTHENTICATED(401),
    /** Le jeton est valide mais ne porte pas le droit requis par l'opération (ADR-0008 §3). */
    ACCESS_DENIED(403),
    BUCKET_NOT_FOUND(404),
    OBJECT_NOT_FOUND(404),
    TRANSACTION_NOT_FOUND(404),
    /** Aucun envoi en plusieurs parties ne porte cet identifiant. */
    UPLOAD_NOT_FOUND(404),
    /** Aucune instance de driver configurée ne porte cet identifiant. */
    STORAGE_DRIVER_NOT_FOUND(404),
    BUCKET_ALREADY_EXISTS(409),
    BUCKET_NOT_EMPTY(409),
    /** Remplacement simultané du même objet, ou des réglages de stockage d'un bucket : la requête peut être rejouée. */
    CONCURRENT_UPDATE(409),
    /** La transaction n'est pas dans l'état requis ; propriété {@code transactionStatus} = statut réel. */
    TRANSACTION_CLOSED(409),
    /** L'objet est engagé dans une autre transaction (écriture ou remplacement en attente). */
    OBJECT_LOCKED(409),
    /** L'envoi est finalisé ou abandonné, ou sa transaction n'est plus ouverte : il n'accepte plus rien. */
    UPLOAD_CLOSED(409),
    /**
     * Un envoi en plusieurs parties de l'objet, ou de la transaction à valider, est encore ouvert : l'objet n'a pas
     * encore de contenu. Le client finalise ou abandonne l'envoi.
     */
    UPLOAD_IN_PROGRESS(409),
    /** Le contenu dépasse la taille maximale d'un objet ; refusé avant d'être reçu. */
    OBJECT_TOO_LARGE(413),
    RANGE_NOT_SATISFIABLE(416),
    /** Le support de stockage (disque, backend S3…) a échoué. */
    STORAGE_ERROR(500),
    INTERNAL_ERROR(500),
    /** Les envois en plusieurs parties sont désactivés sur ce serveur ({@code ostore.multipart.enabled}). */
    MULTIPART_DISABLED(501);

    /** Nom de la propriété du {@code ProblemDetail} qui porte le code. */
    public static final String PROPERTY = "code";

    private final int httpStatus;

    ErrorCode(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    /** Statut HTTP associé au code. */
    public int httpStatus() {
        return httpStatus;
    }
}
