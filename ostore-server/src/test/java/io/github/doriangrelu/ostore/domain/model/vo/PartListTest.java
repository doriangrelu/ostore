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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.doriangrelu.ostore.domain.exception.InvalidPartListException;
import io.github.doriangrelu.ostore.domain.exception.PartTooSmallException;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Liste finale des parties d'un envoi (ADR-0010) : règle pure et combinatoire (ADR-0011). */
class PartListTest {

    private static final long MIN = 100;
    private static final String MD5_1 = "0123456789abcdef0123456789abcdef";
    private static final String MD5_2 = "fedcba9876543210fedcba9876543210";
    private static final String MD5_3 = "00112233445566778899aabbccddeeff";

    /** Parties reçues : 1 et 2 à la taille minimale, 3 plus petite (dernière possible). */
    private static final Map<Integer, UploadPart> RECEIVED =
            Map.of(1, part(1, MIN, MD5_1), 2, part(2, MIN, MD5_2), 3, part(3, 10, MD5_3));

    @Test
    void should_compute_size_and_multipart_etag() throws Exception {
        var list = PartList.of(
                List.of(new PartList.Requested(1, MD5_1), new PartList.Requested(2, MD5_2.toUpperCase())),
                RECEIVED,
                MIN);

        // ETag S3 : MD5 de la concaténation des MD5 binaires des parties, suivi du nombre de parties
        var digest = MessageDigest.getInstance("MD5");
        digest.update(HexFormat.of().parseHex(MD5_1));
        digest.update(HexFormat.of().parseHex(MD5_2));
        assertThat(list.etag()).isEqualTo(HexFormat.of().formatHex(digest.digest()) + "-2");
        assertThat(list.size()).isEqualTo(2 * MIN);
        assertThat(list.parts()).extracting(UploadPart::partNumber).containsExactly(1, 2);
    }

    @Test
    void should_accept_a_last_part_smaller_than_the_minimum() {
        var list =
                PartList.of(List.of(new PartList.Requested(1, MD5_1), new PartList.Requested(3, MD5_3)), RECEIVED, MIN);

        assertThat(list.size()).isEqualTo(MIN + 10);
        assertThat(list.etag()).endsWith("-2");
    }

    static List<List<PartList.Requested>> invalidLists() {
        return List.of(
                List.of(), // vide
                List.of(new PartList.Requested(2, MD5_2), new PartList.Requested(1, MD5_1)), // décroissante
                List.of(new PartList.Requested(1, MD5_1), new PartList.Requested(1, MD5_1)), // doublon
                List.of(new PartList.Requested(1, MD5_1), new PartList.Requested(4, MD5_1)), // non reçue
                List.of(new PartList.Requested(1, MD5_2))); // autre ETag
    }

    @ParameterizedTest
    @MethodSource("invalidLists")
    void should_refuse_an_invalid_list(List<PartList.Requested> requested) {
        assertThatThrownBy(() -> PartList.of(requested, RECEIVED, MIN)).isInstanceOf(InvalidPartListException.class);
    }

    @Test
    void should_refuse_a_part_smaller_than_the_minimum_unless_it_is_the_last() {
        var received = Map.of(3, part(3, 10, MD5_3), 4, part(4, MIN, MD5_1));
        var requested = List.of(new PartList.Requested(3, MD5_3), new PartList.Requested(4, MD5_1));

        assertThatThrownBy(() -> PartList.of(requested, received, MIN))
                .isInstanceOf(PartTooSmallException.class)
                .hasMessageContaining("Part 3");
    }

    private static UploadPart part(int number, long size, String md5) {
        return new UploadPart(number, new BlobLocation("local", "parts/" + number), size, md5, Instant.EPOCH);
    }

    @Test
    void tells_an_assembled_etag_from_a_content_md5() {
        assertThat(PartList.isAssembledEtag("2ab240db5aaf06ea4f7c39199f74f207-1"))
                .isTrue();
        assertThat(PartList.isAssembledEtag("700aa0744adb997ef795992d3cfe9378")).isFalse();
    }
}
