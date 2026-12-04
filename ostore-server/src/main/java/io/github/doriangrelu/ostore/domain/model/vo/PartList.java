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
package io.github.doriangrelu.ostore.domain.model.vo;

import io.github.doriangrelu.ostore.domain.exception.InvalidPartListException;
import io.github.doriangrelu.ostore.domain.exception.PartTooSmallException;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Liste finale des parties d'un envoi, telle que le client la donne à la finalisation, vérifiée contre les parties
 * reçues (ADR-0010).
 *
 * <p>Règles : liste non vide, numéros strictement croissants (donc sans doublon), chaque numéro reçu avec cet ETag,
 * chaque partie sauf la dernière d'au moins la taille minimale. L'ETag de l'objet assemblé suit la convention S3 :
 * MD5 de la concaténation des MD5 binaires des parties, suivi de {@code -N} ; il se calcule sans relire le contenu.
 *
 * @param parts parties retenues, dans l'ordre de la liste
 * @param size taille de l'objet assemblé, somme des parties
 * @param etag ETag de l'objet assemblé
 */
public record PartList(List<UploadPart> parts, long size, String etag) {

    public PartList {
        parts = List.copyOf(parts);
        Objects.requireNonNull(etag, "etag");
    }

    /**
     * Partie demandée par le client : numéro et ETag qu'il a reçus à l'envoi.
     *
     * @param partNumber numéro de la partie
     * @param etag ETag renvoyé à l'envoi de la partie (MD5 hexadécimal)
     */
    public record Requested(int partNumber, String etag) {

        public Requested {
            Objects.requireNonNull(etag, "etag");
        }
    }

    /**
     * Vérifie la liste demandée contre les parties reçues.
     *
     * @param received parties reçues, par numéro
     * @param minPartSize taille minimale de chaque partie sauf la dernière
     * @throws InvalidPartListException si la liste est vide, non croissante, ou cite une partie non reçue ou un autre
     *     ETag que celui reçu
     * @throws PartTooSmallException si une partie autre que la dernière est plus petite que le minimum
     */
    public static PartList of(List<Requested> requested, Map<Integer, UploadPart> received, long minPartSize) {
        if (requested.isEmpty()) {
            throw new InvalidPartListException("the list of parts is empty");
        }
        var parts = new ArrayList<UploadPart>(requested.size());
        int previous = 0;
        for (var entry : requested) {
            if (entry.partNumber() <= previous) {
                throw new InvalidPartListException("part numbers must be strictly increasing, %d follows %d"
                        .formatted(entry.partNumber(), previous));
            }
            var part = received.get(entry.partNumber());
            if (part == null || !part.md5Hex().equalsIgnoreCase(entry.etag())) {
                throw new InvalidPartListException(
                        "part %d was not received with ETag %s".formatted(entry.partNumber(), entry.etag()));
            }
            parts.add(part);
            previous = entry.partNumber();
        }
        for (var part : parts.subList(0, parts.size() - 1)) {
            if (part.size() < minPartSize) {
                throw new PartTooSmallException(part.partNumber(), part.size(), minPartSize);
            }
        }
        long size = parts.stream().mapToLong(UploadPart::size).sum();
        return new PartList(parts, size, etagOf(parts));
    }

    /**
     * Un ETag d'objet assemblé ({@code <md5 des MD5 des parties>-<nombre de parties>}) n'est pas le MD5 de son contenu,
     * à la différence de celui d'un dépôt simple (MD5 hexadécimal, sans tiret) : il ne se recalcule pas sur une copie.
     *
     * @param etag ETag d'un objet
     * @return {@code true} si l'objet a été assemblé à partir de parties
     */
    public static boolean isAssembledEtag(String etag) {
        return etag.indexOf('-') >= 0;
    }

    private static String etagOf(List<UploadPart> parts) {
        var digest = md5();
        var hex = HexFormat.of();
        parts.forEach(part -> digest.update(hex.parseHex(part.md5Hex())));
        return hex.formatHex(digest.digest()) + "-" + parts.size();
    }

    private static MessageDigest md5() {
        try {
            return MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 is required by the Java platform", e);
        }
    }
}
