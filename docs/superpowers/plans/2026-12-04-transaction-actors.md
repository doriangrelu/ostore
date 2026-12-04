# Transaction actors (T5.6) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Record who opened, closed and last extended each transaction (token `sub` and display name), and show it in
the API and the console, without restricting anyone.

**Architecture:** A domain value object `Actor(sub, name)` is carried by `Transaction` (`openedBy`, `closedBy`,
`lastExtendedBy`). The application gets the caller through an outbound port `CurrentActor`, implemented from the Spring
Security context; the use cases still check no rights. Persistence adds six nullable columns to `OST_TRANSACTION`
(embedded columns in `TransactionEntity`), and the contract adds `ActorResponse` fields to the transaction responses.

**Tech Stack:** Java 25 records, Spring Data JDBC `@Embedded.Nullable`, Flyway (PostgreSQL and Oracle), Spring
Security context, SvelteKit console, openapi-fetch.

**Spec:** `docs/superpowers/specs/2026-12-04-transaction-actors-design.md` (user decisions of 2026-12-04).

## Global Constraints

- Transactions stay shared: no operation is refused because of who calls it.
- Actor `sub` = `Authentication.getName()`; `name` = `preferred_username` when present, otherwise the `sub` (same rule
  as `GET /api/v1/me`, one implementation).
- Security off, or no authenticated caller (expiration job): no actor recorded, never an error.
- Columns: `OPENED_BY_SUB`, `OPENED_BY_NAME`, `CLOSED_BY_SUB`, `CLOSED_BY_NAME`, `EXTENDED_BY_SUB`,
  `EXTENDED_BY_NAME`, nullable, 255 characters (`VARCHAR(255)` / `VARCHAR2(255 CHAR)`), with column comments; longer
  values are truncated by `Actor`.
- Code in English, Javadoc and docs in French; `db-migration` skill for the migrations; `integration-test` skill for ITs.

## Review Focus

- A commit or rollback that is a no-op (already closed): `closedBy` keeps the first closer.
- Expiration (job) after an extension: `closedBy` stays empty, `lastExtendedBy` kept.
- Implicit transaction opened by a deposit with `X-OStore-Pending-Ttl`: `openedBy` recorded.
- Console session (OIDC user): `name` is the `preferred_username`, `sub` the subject — not the access token's claims of
  another user.
- Opaque tokens: same `sub` and `name` as JWT (introspection principal).

---

### Task 1: Record actors (domain, application, persistence, API)

**Files:**
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/domain/model/vo/Actor.java`
- Modify: `ostore-server/src/main/java/io/github/doriangrelu/ostore/domain/model/Transaction.java`
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/application/port/out/CurrentActor.java`
- Modify: `application/service/TransactionService.java`, `application/service/ObjectService.java` (implicit
  transaction), `infrastructure/config/UseCaseConfiguration.java`
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/security/SecurityContextActor.java`
  (display-name rule shared with `IdentityDtoMapper`, single source)
- Modify: `infrastructure/persistence/entity/TransactionEntity.java` (embedded `ActorColumns`, prefixes `OPENED_BY_`,
  `CLOSED_BY_`, `EXTENDED_BY_`)
- Create: `ostore-server/src/main/resources/db/migration/{postgresql,oracle}/V1_7_0_001__transaction_actors.sql` and
  `V1_7_0_002__transaction_actors_comments.sql`
- Create: `ostore-contract/src/main/java/io/github/doriangrelu/ostore/contract/dto/ActorResponse.java`
- Modify: `TransactionResponse`, `TransactionSummaryResponse` (`openedBy`, `closedBy`, `lastExtendedBy`, nullable),
  `api/rest/mapper/TransactionDtoMapper.java`
- Test: `domain/model/TransactionTest.java`, `domain/model/vo/ActorTest.java`, `it/scenario/SecurityScenarios.java`,
  `it/TransactionPostgresIT.java` (security off), `it/ConsoleLoginPostgresIT.java`

**Interfaces:**
- Produces: `record Actor(String sub, String name)`; `Transaction.open(reference, ttl, now, Optional<Actor>)`,
  `commit(now, Optional<Actor>)`, `rollback(now, Optional<Actor>)`, `extend(ttl, now, policy, Optional<Actor>)`,
  `expire(now)`; accessors `openedBy()`, `closedBy()`, `lastExtendedBy()` returning `@Nullable Actor`;
  `interface CurrentActor { Optional<Actor> get(); }`; contract `record ActorResponse(String sub, String name)`.

- [ ] **Step 1: Failing tests**
  - `ActorTest`: blank `sub` refused; `name` and `sub` longer than 255 truncated to 255.
  - `TransactionTest`: `open` sets `openedBy`; `extend` sets `lastExtendedBy`; `commit` sets `closedBy`, a second
    `commit` by another actor keeps the first; `rollback` sets `closedBy`; `expire` leaves `closedBy` null and keeps
    `lastExtendedBy`; empty actor everywhere → all null.
  - `SecurityScenarios.should_record_who_acts_on_a_transaction` (JWT and opaque): writer opens (`openedBy.name` =
    `service-account-ostore-writer`, `sub` non blank and different from the name), admin extends
    (`lastExtendedBy.name` = `service-account-ostore-admin`), writer commits (`closedBy` = writer); the list shows
    `openedBy`; a deposit with `X-OStore-Pending-Ttl` by the writer opens a transaction whose `openedBy` is the writer.
  - `TransactionPostgresIT` (security off): open, extend, commit → `openedBy`, `lastExtendedBy`, `closedBy` null.
  - `ConsoleLoginPostgresIT`: a transaction opened through the console session has `openedBy.name` = `console-admin`.
- [ ] **Step 2: Run** `./mvnw -B -ntp verify -pl ostore-server -am -Dit.test='SecurityJwtPostgresIT,TransactionPostgresIT' -Dtest='TransactionTest,ActorTest' -Dsurefire.failIfNoSpecifiedTests=false`
  — Expected: compilation errors, then FAIL on the new assertions.
- [ ] **Step 3: Implement** in the order domain → migrations → entity → port and adapter → services → contract and
  mapper. No-op commit or rollback returns the same instance (idempotence unchanged).
- [ ] **Step 4: Run** the same command plus `SecurityOpaquePostgresIT,ConsoleLoginPostgresIT` — Expected: PASS.
  Then the full verify (`'-Dit.test=!*OracleIT'`) — Expected: BUILD SUCCESS.
- [ ] **Step 5: Commit** `feat(transactions): record who opens, closes and extends a transaction` (`Refs: T5.6`), push
  both remotes.

### Task 2: Console, ADR and docs

**Files:**
- Modify: `ostore-console/src/main/frontend/src/routes/transactions/+page.svelte` (column "Opened by"),
  `routes/transactions/[id]/+page.svelte` (opened by, closed by, last extended by; name shown, `sub` in the title
  attribute), `src/lib/i18n/en.ts`, `fr.ts`; a small `actor-name.svelte` component if both pages need it
- Modify: `docs/adr/0008-api-authentication.md` (new §5 « Transactions partagées, acteurs tracés », status line
  « révisé le 2026-12-04 »), `docs/console.md` (transactions screen), `docs/guide/transactions.md` (response fields),
  `SECURITY.md` (remove the known limit), `docs/PLAN.md` (remove the risk row), `docs/TASKS.md` (T5.6 reworded and ✅)

- [ ] **Step 1: Generate** the client (`npm run generate`) and write the console changes; `npm run check`, `npm run test`
  — Expected: 0 errors, all tests pass.
- [ ] **Step 2: Browser check** on the compose or a secured local run: list and detail show the actors after open,
  extend and commit from the console and from `curl`; no CSP violation.
- [ ] **Step 3: Docs** as listed; full verify green.
- [ ] **Step 4: Commit** `feat(console): show who acted on a transaction` (`Refs: T5.6`), push both remotes, CI green,
  T5.6 ✅.
