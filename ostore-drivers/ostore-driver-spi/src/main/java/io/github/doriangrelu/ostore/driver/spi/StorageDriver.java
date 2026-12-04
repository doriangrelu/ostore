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

import io.github.doriangrelu.ostore.driver.spi.exception.BlobNotFoundException;
import io.github.doriangrelu.ostore.driver.spi.exception.StorageException;
import io.github.doriangrelu.ostore.driver.spi.layout.BlobPathLayout;
import io.github.doriangrelu.ostore.driver.spi.layout.DateBlobPathLayout;
import io.github.doriangrelu.ostore.driver.spi.model.BlobPath;
import io.github.doriangrelu.ostore.driver.spi.model.ByteRange;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;

/**
 * Support physique de stockage des blobs (contenus binaires) d'OStore.
 *
 * <p>Un driver ne connaît ni les buckets, ni les clés utilisateur, ni les transactions : il range chaque blob
 * exactement au {@link BlobPath} reçu (calculé par une {@link BlobPathLayout} et stocké en base), sous sa
 * propre racine, sans réorganisation. Toutes les opérations travaillent
 * <b>en flux</b> : aucune implémentation ne doit charger un blob entier en mémoire.
 *
 * <p>Toute implémentation doit passer le kit de conformité fourni par le {@code test-jar} de ce module.
 */
public interface StorageDriver {

    /** Identifiant de l'instance configurée (ex. {@code local}), référencé par les buckets. */
    String id();

    /**
     * Stratégie d'organisation des chemins recommandée pour ce support, utilisée quand la configuration de
     * l'instance n'en impose pas ({@code ostore.storage.drivers.<id>.layout}). Un driver la redéfinit si
     * son support l'exige.
     *
     * @return nom d'une {@link BlobPathLayout} ({@code date} par défaut)
     */
    default String defaultLayout() {
        return DateBlobPathLayout.NAME;
    }

    /**
     * Écrit un nouveau blob.
     *
     * <p>L'écriture est atomique du point de vue des lecteurs : un blob partiellement écrit n'est
     * jamais visible. En cas d'échec, aucun blob n'est laissé sous cette clé.
     *
     * @param key chemin du blob, inédit
     * @param content contenu, lu jusqu'à la fin du flux ; non fermé par le driver
     * @param size taille annoncée en octets (certains backends l'exigent avant l'envoi)
     * @throws StorageException si l'écriture échoue
     */
    void write(BlobPath key, InputStream content, long size);

    /**
     * Ouvre un blob en lecture ; l'appelant ferme le flux.
     *
     * @param range plage d'octets, déjà résolue et comprise dans le blob, ou vide pour tout le contenu
     * @throws BlobNotFoundException si le blob n'existe pas
     */
    InputStream read(BlobPath key, Optional<ByteRange> range);

    /**
     * Copie un blob <b>dans le support</b>, sans que son contenu transite par le serveur (ADR-0018 §3). Optionnelle :
     * un driver qui ne sait pas le faire renvoie {@code false}, et le serveur copie alors en flux ({@link #read}
     * puis {@link #write}). La copie est atomique comme une écriture, et la source reste intacte.
     *
     * @param source blob existant
     * @param target chemin du nouveau blob, inédit
     * @return {@code true} si la copie est faite, {@code false} si le driver n'a pas de copie native
     * @throws BlobNotFoundException si la source n'existe pas (seulement si la copie native est prise en charge)
     * @throws StorageException si la copie échoue
     */
    default boolean copy(BlobPath source, BlobPath target) {
        return false;
    }

    /**
     * Assemble des blobs <b>dans le support</b>, sans que leur contenu transite par le serveur (ADR-0018 §3).
     * Optionnelle : un driver qui ne sait pas le faire, ou dont le support refuse ces parties (ex. parties trop
     * petites pour S3), renvoie {@code false} sans rien écrire, et le serveur assemble alors en flux. L'assemblage est
     * atomique comme une écriture, et les parties restent intactes.
     *
     * @param parts blobs existants, dans l'ordre de concaténation
     * @param target chemin du nouveau blob, inédit
     * @return {@code true} si {@code target} contient la concaténation des parties, {@code false} si le driver n'a
     *     pas d'assemblage natif pour elles (rien n'est écrit)
     * @throws BlobNotFoundException si une partie n'existe pas (seulement si l'assemblage natif est pris en charge)
     * @throws StorageException si l'assemblage échoue
     */
    default boolean compose(List<BlobPath> parts, BlobPath target) {
        return false;
    }

    /** Supprime un blob ; sans effet s'il n'existe pas (idempotent). */
    void delete(BlobPath key);

    /** Indique si le blob existe. */
    boolean exists(BlobPath key);

    /**
     * Adresse d'un blob sur le support, pour le diagnostic : chemin absolu d'un fichier, URI {@code s3://}… Elle
     * ne contient jamais de secret (identifiants, jeton, URL signée). Le blob n'a pas besoin d'exister.
     *
     * @return l'adresse, vide si le driver ne sait pas la donner (comportement par défaut)
     */
    default Optional<String> address(BlobPath key) {
        return Optional.empty();
    }
}
