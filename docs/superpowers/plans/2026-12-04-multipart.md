# Multipart upload (M6) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a client (and the console) upload an object in numbered parts, in parallel and resumably, then assemble
them into a single blob, for a new object or to replace an existing one.

**Architecture:** An `Upload` aggregate (tables `OST_UPLOAD`, `OST_UPLOAD_PART`) reserves its object at start by
reusing the existing write path with an **empty content**: the object (or its pending replacement) is an ordinary
`PENDING` row of its transaction, so ADR-0016 locks, visibility, rollback and expiry apply unchanged. Each part is an
ordinary blob written by `BlobWriter`. `complete` assembles the parts outside any database lock — natively through a
new optional SPI method `compose`, otherwise by streaming — then sets the assembled content on the pending row and,
in header-less mode, commits the upload's internal transaction.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring Data JDBC, Flyway (PostgreSQL and Oracle), AWS SDK v2
(`UploadPartCopy`), SvelteKit console with openapi-fetch.

**Spec:** `docs/superpowers/specs/2026-12-04-multipart-design.md` (user decisions of 2026-12-04).

## Global Constraints

- Multipart is a client option; a simple upload stays as it is. An assembled object is single-blob: copy, storage
  migration, storage details, purge and replacement do not change.
- Parts 1 to 10 000; each ≥ `ostore.multipart.min-part-size` (5 MiB) except the last of the final list; each part and
  the sum bounded by `ostore.limits.max-object-size` (`413 OBJECT_TOO_LARGE`).
- Object ETag `md5(concatenated binary MD5 of the parts)-N`; size = sum of the parts; the assembled content is never
  re-read to compute them.
- Transaction at start: no header → internal transaction of TTL `ostore.multipart.default-ttl` (`PT24H`), committed by
  `complete` (object `ACTIVE`); `X-OStore-Pending-Ttl` or `X-OStore-Transaction-Id` → object pending until the client
  commits. `default-ttl ≤ ostore.transactions.max-ttl`, checked at startup. No automatic extension.
- Finalisation is synchronous; assembly runs outside any database lock.
- `ostore.multipart.enabled=false` → `501 MULTIPART_DISABLED` on every upload endpoint.
- Write right for every upload endpoint. Code in English, Javadoc and docs in French; `db-migration` skill for the
  migrations, `integration-test` skill for ITs, `new-adr` rules for the ADR revision.
- SPI change is compatible: `compose` is a default method returning `false`.

## Review Focus

- Two parts of one upload sent concurrently, and the same part number sent twice concurrently: both recorded once,
  the loser's blob purged, no `500` (Task 2, `should_accept_parts_in_parallel_and_keep_the_last_resent_part`).
- A part sent after `complete`, after `DELETE`, or after the transaction expired: refused (`409 UPLOAD_CLOSED` or
  `404`), and its blob never left orphaned (Task 2 and Task 3).
- A commit of a transaction whose upload is still open: refused with `409 UPLOAD_IN_PROGRESS`, transaction still
  open (Task 3).
- S3 assembly with parts below S3's 5 MiB minimum (lowered `min-part-size`): falls back to streaming instead of
  failing (Task 1, `S3StorageDriverIT`).
- A part whose size would push the received total over the limit: refused before writing (Task 2).

---

### Task 1: Native assembly in the driver SPI

**Files:**
- Modify: `ostore-drivers/ostore-driver-spi/src/main/java/io/github/doriangrelu/ostore/driver/spi/StorageDriver.java`
- Modify: `ostore-drivers/ostore-driver-filesystem/src/main/java/io/github/doriangrelu/ostore/driver/filesystem/FilesystemStorageDriver.java`
- Modify: `ostore-drivers/ostore-driver-s3/src/main/java/io/github/doriangrelu/ostore/driver/s3/S3StorageDriver.java`
- Test: `ostore-drivers/ostore-driver-spi/src/test/java/io/github/doriangrelu/ostore/driver/spi/conformance/StorageDriverConformanceTest.java`, the S3 driver IT (S3Mock)

**Interfaces:**
- Produces: `default boolean compose(List<BlobPath> parts, BlobPath target)` on `StorageDriver`: `false` = no native
  assembly, nothing written; `true` = `target` holds the concatenation of `parts` in order, parts intact.

- [ ] **Step 1: Failing tests**
  - Conformance kit `should_compose_parts_in_order_when_supported`: three parts (6 MiB, 6 MiB, 1 KiB of synthetic
    content); if `compose` returns `true`, `read(target)` equals the concatenation and every part still reads
    identically; if `false`, `exists(target)` is `false`.
  - FileSystem: the kit run must see `true`.
  - S3 IT: parts of 6 MiB + 1 KiB → `true`, content identical, no multipart upload left open; parts of 1 MiB + 1 KiB →
    `false` (below S3's 5 MiB minimum), nothing written.
- [ ] **Step 2: Run** `./mvnw -B -ntp verify -pl ostore-drivers/ostore-driver-spi,ostore-drivers/ostore-driver-filesystem,ostore-drivers/ostore-driver-s3 -am`
  — Expected: compilation error, then FAIL.
- [ ] **Step 3: Implement**
  - SPI default returns `false`, Javadoc in French (contract above, ADR-0018 §3 style).
  - FileSystem: concatenate with `FileChannel.transferTo` into a temporary file next to the target, then
    `ATOMIC_MOVE` (same as `write`); temporary file deleted on failure.
  - S3: return `false` if any part but the last is < 5 MiB or the list has more than 10 000 parts; otherwise
    `CreateMultipartUpload`, one `UploadPartCopy` per part (by ranges of at most 5 GiB for a larger part), then
    `CompleteMultipartUpload`; `AbortMultipartUpload` on any failure, even from an interrupted thread (reuse the
    existing abort helper).
- [ ] **Step 4: Run** the same command — Expected: BUILD SUCCESS.
- [ ] **Step 5: Commit** `feat(drivers): assemble blobs natively` (`Refs: T6.1`), push both remotes.

### Task 2: Upload a new object in parts (API, domain, persistence, service)

**Files:**
- Create (domain): `domain/model/Upload.java` (record: `id`, `bucketId`, `objectId`, `@Nullable replaces` false here,
  `transactionId`, `autoCommit`, `status` (`UploadStatus` OPEN/COMPLETED/ABORTED), `createdAt`),
  `domain/model/UploadPart.java` (`partNumber`, `BlobLocation blob`, `size`, `md5Hex`, `createdAt`),
  `domain/model/vo/PartList.java` (validates the final list and computes the multipart ETag),
  exceptions `MultipartDisabledException`, `UploadNotFoundException`, `UploadClosedException`,
  `InvalidPartListException`, `PartTooSmallException`, `InvalidPartNumberException`
- Create (application): `application/port/in/UploadUseCases.java`, `application/port/out/UploadRepository.java`,
  `application/service/UploadService.java`, commands `StartUploadCommand`, `PutPartCommand`, `CompleteUploadCommand`
- Modify: `application/service/BlobWriter.java` (`compose`), `infrastructure/config/UseCaseConfiguration.java`
- Create (infrastructure): `infrastructure/properties/MultipartProperties.java`, `persistence/entity/UploadEntity.java`,
  `UploadPartEntity.java`, `persistence/repository/UploadEntityRepository.java`, `persistence/adapter/JdbcUploadRepository.java`
- Create migrations `db/migration/{postgresql,oracle}/V1_8_0_001__upload_tables.sql`, `_002__upload_indexes.sql`,
  `_003__upload_primary_unique_keys.sql`, `_004__upload_check_constraints.sql`, `_006__upload_comments.sql`
- Contract: `contract/api/UploadApi.java`, `ApiPaths` (`BUCKET_UPLOADS`, `UPLOAD`, `UPLOAD_PART`, `UPLOAD_COMPLETE`),
  DTOs `StartUploadRequest(@Nullable String name, @Nullable String contentType, @Nullable Map<String,String> metadata)`,
  `UploadResponse(UUID uploadId, UUID objectId, UUID transactionId, Instant expiresAt, long minPartSize, UploadStatus status, List<PartResponse> parts)`,
  `PartResponse(int partNumber, long size, String etag)`, `CompleteUploadRequest(List<CompletedPart> parts)`,
  `CompletedPart(int partNumber, String etag)`, `UploadStatus`; `ErrorCode`: `MULTIPART_DISABLED(501)`,
  `UPLOAD_NOT_FOUND(404)`, `UPLOAD_CLOSED(409)`, `INVALID_PART_LIST(400)`, `PART_TOO_SMALL(400)`,
  `INVALID_PART_NUMBER(400)`
- Create: `api/rest/controller/UploadController.java`, `api/rest/mapper/UploadDtoMapper.java`; modify
  `RestExceptionHandler`, `ApiAuthorizationRules` (upload routes = write)
- Regenerate `ostore-console/src/main/frontend/openapi/ostore.json` (`OSTORE_OPENAPI_UPDATE=true`, `OpenApiIT`)
- Test: `it/scenario/MultipartScenarios.java`, `it/MultipartPostgresIT.java`, `it/MultipartOracleIT.java`,
  `it/MultipartS3IT.java`, `it/MultipartDisabledPostgresIT.java`, `it/client/UploadRestClient.java`,
  `domain/model/vo/PartListTest.java`

**Interfaces:**
- Consumes: `StorageDriver.compose` (Task 1).
- Produces:
  - `UploadUseCases`: `Upload start(StartUploadCommand)`, `UploadPart putPart(PutPartCommand)`,
    `UploadDetails get(UUID uploadId)`, `StoredObject complete(CompleteUploadCommand)`, `void abort(UUID uploadId)`,
    `boolean hasOpenUpload(UUID objectRowId)`, `void abortOpen(UUID transactionId)` (both used by Task 3).
  - `StartUploadCommand(BucketName bucket, @Nullable UUID replaces, @Nullable String name, @Nullable String contentType, ObjectMetadata metadata, TransactionMode mode)`.
  - `UploadRepository`: `insert`, `find`, `lock(UUID)`, `upsertPart(UUID uploadId, UploadPart) : Optional<UploadPart> replaced`,
    `parts(UUID uploadId)`, `receivedSize(UUID uploadId)`, `markCompleted`, `markAborted`,
    `existsOpenForObject(UUID objectRowId)`, `findOpenByTransaction(UUID transactionId)`.
  - Routes: `POST /api/v1/buckets/{bucket}/uploads` (201), `PUT /api/v1/uploads/{uploadId}/parts/{partNumber}`,
    `GET /api/v1/uploads/{uploadId}`, `POST /api/v1/uploads/{uploadId}/complete`, `DELETE /api/v1/uploads/{uploadId}` (204).

- [ ] **Step 1: Failing tests**
  - `PartListTest`: non-increasing or duplicate numbers → `InvalidPartListException`; unknown number or ETag mismatch →
    `InvalidPartListException`; a non-last part < min → `PartTooSmallException`; ETag of two parts =
    `hex(md5(md5(p1) ‖ md5(p2)))-2` (compute the expected value in the test with `MessageDigest`).
  - `MultipartScenarios` (PG, Oracle; S3 variant runs the same interface with the S3 default driver):
    - `should_upload_parts_out_of_order_and_read_the_assembled_object`: start without header (name, type,
      metadata), send parts 3, 1, 2 (6 MiB, 6 MiB, 100 KiB), `GET /uploads/{id}` lists 1–3, complete with 1–3 →
      `201`, status `ACTIVE`, size = sum, ETag ends with `-3`; full read equals the concatenation; `Range` across
      parts 1–2 returns the exact bytes; the upload's transaction is `COMMITTED`.
    - `should_accept_parts_in_parallel_and_keep_the_last_resent_part`: 8 parts sent from 4 threads, part 2 sent twice
      concurrently with different content; complete with the ETag of the second send of part 2 succeeds and reads
      it; the replaced part blob is purged (`storage().exists` eventually false).
    - `should_leave_the_object_pending_with_a_pending_ttl`: start with `X-OStore-Pending-Ttl: PT10M`, complete →
      object `PENDING`; invisible in the bucket list; commit the transaction → `ACTIVE`, readable.
    - `should_join_an_open_transaction`: start with `X-OStore-Transaction-Id`; complete → `PENDING` in that
      transaction; rollback → object gone, part and assembled blobs purged.
    - `should_discard_an_aborted_upload`: start, two parts, `DELETE` → `204`; object `404`; parts purged; part sent
      afterwards → `409 UPLOAD_CLOSED`; `GET` on an unknown id → `404 UPLOAD_NOT_FOUND`.
    - `should_refuse_invalid_parts_and_lists`: part number 0 and 10 001 → `400 INVALID_PART_NUMBER`; complete with a
      5 MiB − 1 non-last part → `400 PART_TOO_SMALL`; wrong ETag → `400 INVALID_PART_LIST`; a part whose
      `Content-Length` plus the received total exceeds `max-object-size` → `413 OBJECT_TOO_LARGE` before writing
      (run in `ObjectLimitPostgresIT`'s low-limit context or a dedicated IT with a 20 MiB limit).
    - parts not listed in `complete` are purged after completion.
  - `MultipartDisabledPostgresIT` (`ostore.multipart.enabled=false`): start → `501 MULTIPART_DISABLED`.
  - Startup check: a context with `ostore.multipart.default-ttl=P2D` fails to start (`ApplicationContextRunner` or a
    `@SpringBootTest` expecting failure, whichever the existing property tests use).
- [ ] **Step 2: Run** `./mvnw -B -ntp verify -pl ostore-server -am -Dtest=PartListTest -Dit.test='MultipartPostgresIT,MultipartDisabledPostgresIT' -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false`
  — Expected: compilation errors, then FAIL.
- [ ] **Step 3: Implement**, in the order domain → migrations → persistence → service → contract → controller:
  - Tables: `OST_UPLOAD(ID, BUCKET_ID, OBJECT_ID, REPLACES (0/1), TRANSACTION_ID, AUTO_COMMIT (0/1), STATUS, CREATED_AT, VERSION)`,
    `OST_UPLOAD_PART(UPLOAD_ID, PART_NUMBER, DRIVER_ID, STORAGE_KEY, SIZE_BYTES, MD5, CREATED_AT)`, PK
    `(UPLOAD_ID, PART_NUMBER)`, FK to `OST_UPLOAD`, index on `OST_UPLOAD(TRANSACTION_ID, STATUS)` and
    `OST_UPLOAD(OBJECT_ID, STATUS)`; `STATUS IN ('OPEN','COMPLETED','ABORTED')`; same types as `OST_OBJECT` columns.
  - `start`: refuse when disabled; map `TransactionMode.None` to `Pending(multipart.defaultTtl)` with
    `autoCommit = true`; create the object through `ObjectUseCases.create` with an empty content (size 0, the
    requested name, type, metadata) — it becomes the object's `PENDING` row; insert the upload; one unit of work.
  - `putPart`: load the upload (`404`/`409` if not OPEN or its transaction is not open); check number range, then
    `receivedSize + Content-Length ≤ max-object-size` before writing; write the blob with `BlobWriter.write`; in a
    unit of work lock the upload, re-check OPEN and size, `upsertPart`, schedule the replaced part's blob for purge;
    if the re-check fails, schedule the new blob for purge and throw.
  - `complete`: validate with `PartList`; assemble with `BlobWriter.compose(bucket, parts, size, etag, contentType, now)`
    (purge intention first; `driver.compose` then fallback `driver.write` of a lazily chained `SequenceInputStream`
    of `driver.read(part)`); in a unit of work: lock the upload (still OPEN), set the content on the pending row
    (`StoredObject.withContent`, empty blob scheduled for purge), mark COMPLETED, schedule all part blobs for purge;
    then, if `autoCommit`, `TransactionUseCases.commit(transactionId)`. Return the object as the API shows it.
  - `abort`: mark ABORTED and schedule part blobs for purge; then `autoCommit` or `Pending` mode → rollback the
    upload's transaction; joined mode → discard the pending row only (`ObjectRepository.delete` of that row + blob
    purge), the transaction stays open.
  - `MultipartProperties(@DefaultValue("true") boolean enabled, @DefaultValue("PT24H") Duration defaultTtl, @DefaultValue("5MB") DataSize minPartSize)`,
    validated against `TransactionProperties.maxTtl` at startup.
- [ ] **Step 4: Run** the same command plus `MultipartOracleIT,MultipartS3IT,OpenApiIT` (regenerate the spec first) —
  Expected: PASS. Then the full verify (`'-Dit.test=!*OracleIT'`, compose stack stopped) — Expected: BUILD SUCCESS.
- [ ] **Step 5: Commit** `feat(objects): upload a new object in parts` (`Refs: T6.2`), push both remotes.

### Task 3: Replace in parts, and uploads inside transactions

**Files:**
- Modify: `UploadService` (start with `replaces`), `ObjectService` (refuse content-dependent operations on an object
  whose upload is open), `TransactionService` (commit refused while an upload is open; rollback and expiry abort open
  uploads), contract `UploadApi` (`POST /api/v1/objects/{id}/uploads`, `ApiPaths.OBJECT_UPLOADS`), `ErrorCode`
  `UPLOAD_IN_PROGRESS(409)`, exception `UploadInProgressException`
- Test: `MultipartScenarios` (new cases), `TransactionScenarios` untouched

**Interfaces:**
- Consumes: `UploadUseCases.hasOpenUpload`, `abortOpen` (Task 2) — exposed to `ObjectService` and
  `TransactionService` through a narrow outbound port `application/port/out/OpenUploads.java`
  (`boolean existsForObject(UUID objectRowId)`, `void abortAll(UUID transactionId)`) implemented by
  `JdbcUploadRepository`, to avoid a service-to-service cycle.

- [ ] **Step 1: Failing tests** (`MultipartScenarios`)
  - `should_replace_an_object_in_parts`: active object `v1`; start `POST /objects/{id}/uploads` without header;
    during the upload `GET /objects/{id}/content` returns `v1`; a simple `PUT /objects/{id}/content` →
    `409 OBJECT_LOCKED`; complete → same `id`, new content and ETag `-N`; old blob purged.
  - `should_lock_the_target_at_start`: a pending replacement already exists (other transaction) → start →
    `409 OBJECT_LOCKED` before any part.
  - `should_refuse_commit_and_content_while_uploading`: start with `X-OStore-Transaction-Id`; commit →
    `409 UPLOAD_IN_PROGRESS`, transaction still `OPEN`; content and copy of the pending object (with the transaction
    header) → `409 UPLOAD_IN_PROGRESS`; metadata readable (size 0, `PENDING`).
  - `should_abort_open_uploads_when_the_transaction_ends`: one upload rolled back with its transaction and one
    expired (TTL `PT1S`): uploads `ABORTED` (`GET` shows it), parts purged, next part → `409 UPLOAD_CLOSED`.
- [ ] **Step 2: Run** `./mvnw -B -ntp verify -pl ostore-server -am -Dtest=none -Dit.test=MultipartPostgresIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` — Expected: FAIL on the new cases.
- [ ] **Step 3: Implement**: `start` with `replaces` goes through `ObjectUseCases.replace` with an empty content
  (pending replacement row, ADR-0016 lock); `ObjectService.open`, `locate`, `copy`, `replace`, `delete` check
  `OpenUploads.existsForObject` only when the targeted row is pending (no extra query for active objects);
  `TransactionService.commit` checks open uploads before committing; `rollback` and `expire` call
  `OpenUploads.abortAll` in the same unit of work as the pending rows' deletion (purge of part blobs).
- [ ] **Step 4: Run** the same command plus `MultipartOracleIT,TransactionPostgresIT,ObjectPostgresIT` — Expected:
  PASS; full verify — BUILD SUCCESS.
- [ ] **Step 5: Commit** `feat(objects): replace an object in parts` (`Refs: T6.3`), push both remotes.

### Task 4: Bounded-memory parallel upload and documentation

**Files:**
- Test: `it/MultipartPostgresIT.java` (extra test, like `ObjectPostgresIT`'s multi-GiB test)
- Docs: `docs/adr/0010-multipart-upload.md` (revised: assembly instead of composite, M6, routes, transaction modes,
  status note « révisé le 2026-12-04 »), `docs/adr/0018-…md` §3 (mention `compose`), `docs/adr/0007-…md` (SPI
  method list), new `docs/guide/multipart.md` (flow with `curl`, transaction modes, limits, synchronous `complete`
  duration and proxy timeouts), `docs/guide/configuration.md` (`ostore.multipart.*`), `docs/PLAN.md` (M6 row, data
  model `OST_UPLOAD`, `OST_UPLOAD_PART`, risk row « tests de charge légers » closed), `docs/TASKS.md` (M6 section with
  T6.1–T6.5 and their proof), `README.md` if it lists features

- [ ] **Step 1: Test** `should_upload_hundreds_of_megabytes_in_parallel_parts_with_bounded_memory`: assert
  `maxMemory() < 600 MiB`; 600 MiB of `SyntheticContent` in 16 MiB parts sent from 8 threads (each part streamed from
  `SyntheticContent` at its offset); complete; SHA-256 of the full read equals the source; a `Range` of 1 MiB across a
  part boundary equals the source slice.
- [ ] **Step 2: Run** `./mvnw -B -ntp verify -pl ostore-server -am -Dtest=none -Dit.test=MultipartPostgresIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false`
  — Expected: PASS (it is a proof, not a red test: if it fails, the defect is in Task 2's streaming and goes through
  systematic debugging).
- [ ] **Step 3: Docs** as listed; full verify — BUILD SUCCESS.
- [ ] **Step 4: Commit** `docs(multipart): document uploads in parts` with the test (`Refs: T6.4`), push both remotes.

### Task 5: Console uploads in parts

**Files:**
- Create: `ostore-console/src/main/frontend/src/lib/api/uploads.ts` (start, putPart, get, complete, abort),
  `src/lib/upload/multipart.ts` (pure logic: split, parallel queue, retries, resume) and `multipart.test.ts`
- Modify: `src/lib/api/objects.ts` (`uploadObject`/`replaceObject` choose simple or multipart),
  `src/lib/components/content-dialog.svelte` (progress bar, « Reprendre », « Annuler »), `src/lib/i18n/en.ts`, `fr.ts`,
  `docs/console.md`

**Interfaces:**
- Consumes: the routes of Tasks 2 and 3 through the generated client (`npm run generate`).
- Produces: `uploadInParts(file: File, target: {bucket} | {objectId}, options: {partSize = 16 MiB, concurrency = 4, retries = 3, onProgress}) : Promise<Object>`,
  `resume(uploadId, file, options)`; constant `MULTIPART_THRESHOLD = 100 MiB`.

- [ ] **Step 1: Failing tests** (`multipart.test.ts`, fake API): a 40 MiB file → parts of 16, 16, 8 MiB, complete
  with the three ETags in order; never more than 4 parts in flight; a part failing twice then succeeding is retried;
  a part failing 4 times rejects with a resumable error carrying `uploadId`; `resume` lists received parts and sends
  only the missing ones; `start` answering `501` → falls back to the simple upload; progress reaches 100 %.
- [ ] **Step 2: Run** `npm run test` — Expected: FAIL.
- [ ] **Step 3: Implement**: files ≥ `MULTIPART_THRESHOLD` use `uploadInParts` for deposit and replacement (no
  transaction header: the object is active at completion); progress bar fed by bytes acknowledged; « Annuler » calls
  abort; « Reprendre » appears after a resumable error. Threshold and sizes are console constants (ruling: the spec
  said « exposé par la configuration de la console »; a `501` fallback makes a server-side setting unnecessary).
- [ ] **Step 4: Run** `npm run check` and `npm run test` — Expected: 0 errors, all pass. Browser check on the
  compose stack: a 300 MiB file shows progress and lands; cutting the network (offline in devtools) then
  « Reprendre » finishes it; no CSP violation.
- [ ] **Step 5: Commit** `feat(console): upload large files in parts` (`Refs: T6.5`), push both remotes, CI green;
  M6 ✅ in `TASKS.md`.
