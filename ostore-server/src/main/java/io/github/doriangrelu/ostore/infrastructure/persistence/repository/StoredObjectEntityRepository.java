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
package io.github.doriangrelu.ostore.infrastructure.persistence.repository;

import io.github.doriangrelu.ostore.infrastructure.persistence.entity.StoredObjectEntity;
import io.github.doriangrelu.ostore.infrastructure.persistence.projection.BucketUsageRow;
import io.github.doriangrelu.ostore.infrastructure.persistence.projection.ObjectSummaryRow;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.ListCrudRepository;

/**
 * Repository Spring Data JDBC de {@link StoredObjectEntity}.
 *
 * <p>Les listes sont paginées par identifiant croissant (UUID v7, donc ordre de création), comparé octet par
 * octet sur PostgreSQL ({@code UUID}) comme sur Oracle ({@code RAW(16)}). Une liste de bucket ne montre que les
 * objets validés ({@code IX_OST_OBJECT_BUCKET_STATUS}) ; celle d'une transaction montre tout ce qu'elle contient
 * ({@code IX_OST_OBJECT_TRANSACTION}). Une requête par cas : chacune reste simple et ne dépend d'aucun
 * paramètre {@code NULL}, qu'Oracle confond avec la chaîne vide. Le motif {@code LIKE} échappe {@code !},
 * {@code %} et {@code _} avec {@code !}.
 */
public interface StoredObjectEntityRepository extends ListCrudRepository<StoredObjectEntity, UUID> {

    String SUMMARY = "SELECT ID, REPLACES_OBJECT_ID, OBJECT_NAME, SIZE_BYTES, ETAG, CONTENT_TYPE, STATUS, UPDATED_AT"
            + " FROM OST_OBJECT ";
    String ACTIVE_IN_BUCKET = "WHERE BUCKET_ID = :bucketId AND STATUS = 'ACTIVE'";
    String PAGE = " ORDER BY ID FETCH FIRST :limit ROWS ONLY";
    String PENDING_OF = "TRANSACTION_ID = :transactionId AND STATUS = 'PENDING'";
    String REPLACEMENTS_OF = PENDING_OF + " AND REPLACES_OBJECT_ID IS NOT NULL";
    /**
     * Même ligne de purge que {@code JdbcBlobPurgeQueue} et {@code JdbcUploadRepository}, en ensembliste : toute
     * nouvelle colonne va aux trois.
     */
    String PURGE_INSERT = "INSERT INTO OST_BLOB_PURGE (DRIVER_ID, BLOB_PATH, NOT_BEFORE, ATTEMPTS, CREATED_AT)"
            + " SELECT DRIVER_ID, BLOB_PATH, :notBefore, 0, :now FROM OST_OBJECT WHERE ";

    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<StoredObjectEntity> findLockedById(UUID id);

    /** Remplacements en attente d'une transaction (lignes internes). */
    List<StoredObjectEntity> findByTransactionIdAndStatusAndReplacesObjectIdIsNotNull(
            UUID transactionId, String status);

    /** Objets visés par les remplacements en attente d'une transaction, verrouillés en un seul ordre. */
    @Query("SELECT * FROM OST_OBJECT WHERE ID IN (SELECT REPLACES_OBJECT_ID FROM OST_OBJECT WHERE " + REPLACEMENTS_OF
            + ") FOR UPDATE")
    List<StoredObjectEntity> lockReplacementTargets(UUID transactionId);

    /** Commit : planifie la purge des blobs actuels des objets visés par les remplacements. */
    @Modifying
    @Query(PURGE_INSERT + "ID IN (SELECT REPLACES_OBJECT_ID FROM OST_OBJECT WHERE " + REPLACEMENTS_OF + ")")
    int scheduleReplacedBlobsForPurge(UUID transactionId, Instant notBefore, Instant now);

    /** Commit : supprime les métadonnées des objets visés et celles de leurs remplacements. */
    @Modifying
    @Query("DELETE FROM OST_OBJECT_METADATA WHERE OBJECT_ID IN (SELECT REPLACES_OBJECT_ID FROM OST_OBJECT WHERE "
            + REPLACEMENTS_OF + ") OR OBJECT_ID IN (SELECT ID FROM OST_OBJECT WHERE " + REPLACEMENTS_OF + ")")
    int deleteReplacementMetadata(UUID transactionId);

    /** Commit : supprime les lignes internes des remplacements, dont les blobs sont repris par les objets visés. */
    @Modifying
    @Query("DELETE FROM OST_OBJECT WHERE " + REPLACEMENTS_OF)
    int deleteReplacementRows(UUID transactionId);

    /** Annulation, expiration : planifie la purge des blobs de toutes les écritures en attente. */
    @Modifying
    @Query(PURGE_INSERT + PENDING_OF)
    int schedulePendingBlobsForPurge(UUID transactionId, Instant notBefore, Instant now);

    /** Annulation, expiration : supprime les métadonnées des écritures en attente. */
    @Modifying
    @Query("DELETE FROM OST_OBJECT_METADATA WHERE OBJECT_ID IN (SELECT ID FROM OST_OBJECT WHERE " + PENDING_OF + ")")
    int deletePendingMetadata(UUID transactionId);

    /** Annulation, expiration : supprime les écritures en attente. */
    @Modifying
    @Query("DELETE FROM OST_OBJECT WHERE " + PENDING_OF)
    int deletePendingRows(UUID transactionId);

    boolean existsByBucketId(UUID bucketId);

    /** Nombre et volume des objets validés d'un bucket (index {@code IX_OST_OBJECT_BUCKET_STATUS}). */
    @Query("SELECT COUNT(*) AS OBJECT_COUNT, COALESCE(SUM(SIZE_BYTES), 0) AS TOTAL_SIZE FROM OST_OBJECT "
            + ACTIVE_IN_BUCKET)
    BucketUsageRow usageOf(UUID bucketId);

    long countByTransactionId(UUID transactionId);

    Optional<StoredObjectEntity> findByReplacesObjectId(UUID replacesObjectId);

    @Modifying
    @Query("""
            UPDATE OST_OBJECT SET STATUS = 'ACTIVE', VERSION = VERSION + 1
            WHERE TRANSACTION_ID = :transactionId AND STATUS = 'PENDING' AND REPLACES_OBJECT_ID IS NULL""")
    int activatePending(UUID transactionId);

    /** Nouvel emplacement du blob d'un objet actif, s'il est encore à l'emplacement attendu (migration). */
    @Modifying
    @Query("""
            UPDATE OST_OBJECT SET DRIVER_ID = :driverId, BLOB_PATH = :blobPath, STORAGE_REVISION = :revision,
                VERSION = VERSION + 1
            WHERE ID = :id AND DRIVER_ID = :expectedDriverId AND BLOB_PATH = :expectedPath
                AND STATUS = 'ACTIVE' AND REPLACES_OBJECT_ID IS NULL AND STORAGE_REVISION < :revision""")
    int moveBlob(
            UUID id, String expectedDriverId, String expectedPath, String driverId, String blobPath, long revision);

    @Query(SUMMARY + ACTIVE_IN_BUCKET + PAGE)
    List<ObjectSummaryRow> listFirst(UUID bucketId, int limit);

    @Query(SUMMARY + ACTIVE_IN_BUCKET + " AND ID > :after" + PAGE)
    List<ObjectSummaryRow> listAfter(UUID bucketId, UUID after, int limit);

    @Query(SUMMARY + ACTIVE_IN_BUCKET + " AND OBJECT_NAME LIKE :pattern ESCAPE '!'" + PAGE)
    List<ObjectSummaryRow> listFirstByName(UUID bucketId, String pattern, int limit);

    @Query(SUMMARY + ACTIVE_IN_BUCKET + " AND OBJECT_NAME LIKE :pattern ESCAPE '!' AND ID > :after" + PAGE)
    List<ObjectSummaryRow> listAfterByName(UUID bucketId, String pattern, UUID after, int limit);

    @Query(SUMMARY + "WHERE TRANSACTION_ID = :transactionId" + PAGE)
    List<ObjectSummaryRow> listFirstByTransaction(UUID transactionId, int limit);

    @Query(SUMMARY + "WHERE TRANSACTION_ID = :transactionId AND ID > :after" + PAGE)
    List<ObjectSummaryRow> listAfterByTransaction(UUID transactionId, UUID after, int limit);
}
