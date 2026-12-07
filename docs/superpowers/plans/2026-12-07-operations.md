# Operations (M7) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let an operator apply OStore's schema himself (offline-rendered SQL, two Oracle accounts, dedicated
tablespaces, grants and synonyms), start the application on it without migrating, and probe its health.

**Architecture:** Health is Spring Boot Actuator, `health` only, on the API port, opened in both security chains.
`ostore.database.migrate=false` swaps Flyway's migrate for a validation that refuses to start with an OStore message.
Oracle grants and synonyms are repeatable scripts in optional Flyway locations, added by configuration. `render-sql`
is a plain-Java command dispatched from `main` before Spring starts: it reads the same classpath scripts, resolves
the same placeholders, and emits each script followed by the Flyway history row Flyway itself would have written.

**Tech Stack:** Java 25, Spring Boot 4.1 (Actuator, Flyway), PostgreSQL and Oracle (Testcontainers
`gvenzl/oracle-free:23-slim-faststart`), Docker.

**Spec:** `docs/superpowers/specs/2026-12-07-operations-design.md` (user decisions of 2026-12-07, and the
« Précisions » section).

## Global Constraints

- Rendered SQL must not diverge from what Flyway executes: same scripts, same order, same placeholder values, same
  history rows (version, script, type, checksum). Proven against a Flyway-migrated database, on both vendors.
- `render-sql` opens no connection and starts no Spring context; invalid arguments → help on stderr, exit code ≠ 0.
- `ostore.database.migrate` defaults to `true`; `false` → validate only, refuse to start on any pending or
  divergent migration (repeatables included).
- Oracle optional locations: `db/optional/oracle/grants`, `db/optional/oracle/synonyms`, scripts `R__`, placeholders
  `${ostore_schema_owner}`, `${ostore_app_user}`, `${ostore_synonym_type}` (`PRIVATE` | `PUBLIC`); every `OST_*`
  table listed explicitly, history table read-only; no PL/SQL; statements end with `;`.
- Identifiers (tablespaces, owner, app user) validated as SQL identifiers, same rule as `DatabaseProperties` today.
- A published migration is never modified; any Oracle object found without its tablespace placeholder gets a **new**
  migration.
- Actuator: only `health` exposed (groups `liveness`, `readiness`, readiness includes the database), details never
  shown, no token; any other `/actuator/**` → `404`.
- Code in English, Javadoc and docs in French; `db-migration` skill for SQL, `integration-test` skill for ITs,
  `new-adr` rules for ADRs; `package-info.java` with the licence header for any new package.

## Review Focus

- A tablespace or owner name with lower case or quotes (`ostore_data`, `"X"`): validated or refused the same way by
  the application and by `render-sql`; never injected raw (Task 3 and Task 4 unit tests).
- `--from` equal to the latest version: an empty but valid script (comment only), exit 0 (Task 4,
  `should_render_nothing_after_the_latest_version`).
- `migrate=false` on an empty database (no history table): refuses to start with the "found: none" message, does not
  create the history table (Task 2, `should_refuse_to_start_on_an_empty_schema`).
- Re-applying the rendered repeatables after a change of `synonym-type`: the history row is replaced, Flyway still
  validates (Task 4, `should_replace_the_repeatable_history_row_on_re_render`).
- `/actuator/health` behind the console chain with an existing browser session and without one: same anonymous
  answer, no redirect to the login page (Task 1, `should_answer_health_without_login_redirect`).

---

### Task 1: Health probes

**Files:**
- Modify: `ostore-server/pom.xml` (`spring-boot-starter-actuator`), `ostore-server/src/main/resources/application.yml`
  (`management.endpoints.web.exposure.include=health`, `management.endpoint.health.probes.enabled=true`,
  `show-details: never`, readiness group includes `db`)
- Modify: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/config/SecurityConfiguration.java`
  (permit `/actuator/health`, `/actuator/health/**` in both chains, before the bearer matcher; nothing else under
  `/actuator`)
- Modify: `Dockerfile` (`HEALTHCHECK` on `/actuator/health/readiness`; check first whether `eclipse-temurin:25-jre` has
  `curl`/`wget`; if not, use bash `/dev/tcp` or another way that adds no package — state the choice in the report),
  `deploy/docker-compose.yml` (healthcheck of the `ostore` service)
- Create: `docs/adr/0020-health-probes.md` (Accepted, user decision 2026-12-07; options: separate management port with
  storage probe, same port db only = chosen), index line in `docs/adr/README.md`
- Modify: `docs/guide/deploiement.md` (section « Sondes »), `docs/guide/configuration.md`
- Test: `ostore-server/src/test/java/io/github/doriangrelu/ostore/it/HealthPostgresIT.java` (secured, extends
  `SecuredPostgresIntegrationTest`)

**Interfaces:** Produces nothing other tasks consume.

- [ ] **Step 1: Write the failing IT** — scenarios:
  - `should_answer_liveness_and_readiness_without_token`: GET `/actuator/health`, `/actuator/health/liveness`,
    `/actuator/health/readiness` without `Authorization` → `200`, body `{"status":"UP"}` with no `components` /
    `details` key.
  - `should_answer_health_without_login_redirect`: same GET with a `Accept: text/html` header and with a console
    session cookie (use `ConsoleBrowser`) → `200` JSON, never `302`.
  - `should_hide_every_other_actuator_endpoint`: GET `/actuator`, `/actuator/env`, `/actuator/info`,
    `/actuator/metrics` without token → `404`; with an admin token → `404` too.
- [ ] **Step 2: Run it, expect FAIL** — `./mvnw -B -ntp verify -pl ostore-server -Dit.test=HealthPostgresIT
  -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false` → 404 or 401 on `/actuator/health`.
- [ ] **Step 3: Add the starter, properties and security matchers.** If an unexposed actuator path answers 401/403
  instead of 404, permit `/actuator/**` to reach MVC (unexposed endpoints then fall to the 404 handler) rather than
  denying it.
- [ ] **Step 4: Run the IT, expect PASS**; then the full verify (command in Task 4, Step 9).
- [ ] **Step 5: Docker** — `HEALTHCHECK` and compose healthcheck; rebuild the image
  (`./mvnw -B -ntp -q package -DskipTests -Dspotless.check.skip=true -pl ostore-server -am`, `docker build -t
  ostore-local .`), start the demo (`OSTORE_IMAGE=ostore-local docker compose -f deploy/docker-compose.yml up -d`),
  expect `docker inspect --format '{{.State.Health.Status}}' ostore-ostore-1` → `healthy` within 60 s.
- [ ] **Step 6: Docs and commit** — ADR-0020, guide, configuration. `feat(ops): expose liveness and readiness probes`,
  `Refs: T7.1`.

### Task 2: Start on a schema applied separately

**Files:**
- Modify: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/properties/DatabaseProperties.java`
  (add `boolean migrate`, default `true` — keep the record canonical constructor validation)
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/config/SchemaValidationStrategy.java`
  — a `FlywayMigrationStrategy` bean, active when `ostore.database.migrate=false`
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/config/SchemaNotUpToDateException.java`
- Modify: `application.yml` (`ostore.database.migrate: true`, commented)
- Modify: `docs/adr/0005-database-migrations.md` (status « révisé le 2026-12-07 », § Exécution: `migrate=false`,
  `spring.flyway.user`), `docs/guide/configuration.md`, `docs/conventions/database.md`
- Test: `ostore-server/src/test/java/io/github/doriangrelu/ostore/it/SchemaValidationPostgresIT.java`

**Interfaces:**
- Produces: `DatabaseProperties.migrate()`; `SchemaValidationStrategy` (Task 4's ITs start the application with
  `ostore.database.migrate=false` on a schema applied from rendered SQL and rely on it to validate).
- Produces: `SchemaNotUpToDateException(String expectedVersion, @Nullable String foundVersion, List<String>
  pendingOrDivergentScripts)`; message: `Database schema is not up to date: expected version <e>, found <f|none>;
  pending or divergent: <scripts>. Apply the SQL rendered by "render-sql" or set ostore.database.migrate=true.`

- [ ] **Step 1: Write the failing IT** — each scenario prepares the database with a plain `Flyway.configure()` on the
  Testcontainers datasource (same locations, placeholders and history table as `MigrationConfiguration`), then starts
  the application with `SpringApplicationBuilder` and `ostore.database.migrate=false`:
  - `should_start_on_an_up_to_date_schema`: Flyway migrated fully → context starts, `GET /api/v1/buckets` answers.
  - `should_refuse_to_start_on_a_schema_behind`: migrated with `target("1.7.0.006")` → startup fails, root cause
    `SchemaNotUpToDateException`, message contains `expected version 1.8.0.006`, `found 1.7.0.006`,
    `V1_8_0_001__upload_tables.sql`.
  - `should_refuse_to_start_on_an_empty_schema`: nothing applied → message contains `found none`; afterwards the
    history table does not exist.
  - `should_refuse_to_start_on_a_divergent_checksum`: migrated fully, then `UPDATE ost_schema_history SET checksum = 0
    WHERE version = '1.0.0.001'` → refused, the script is listed.
- [ ] **Step 2: Run, expect FAIL** (the application migrates instead of refusing).
- [ ] **Step 3: Implement** — `migrate()` on `DatabaseProperties`; the strategy runs `flyway.info()` / `validate`
  (with `ignoreMigrationPatterns` cleared so pending migrations count), builds the exception from `MigrationInfo`
  states, never calls `migrate`. Expected version = the highest resolved versioned migration.
- [ ] **Step 4: Run, expect PASS**, then full verify.
- [ ] **Step 5: Docs and commit** — `feat(ops): validate the schema instead of migrating it on demand`,
  `Refs: T7.2`.

### Task 3: Oracle deployment with two accounts, tablespaces, grants and synonyms

**Files:**
- Create: `ostore-server/src/main/resources/db/optional/oracle/grants/R__ostore_grants.sql` (as owner: `GRANT SELECT,
  INSERT, UPDATE, DELETE ON <each OST_* table> TO ${ostore_app_user};` and `GRANT SELECT ON OST_SCHEMA_HISTORY TO
  ${ostore_app_user};`)
- Create: `ostore-server/src/main/resources/db/optional/oracle/synonyms/R__ostore_synonyms.sql` (`CREATE OR REPLACE
  ${ostore_synonym_type} SYNONYM …` for each table and the history table; `PRIVATE` → `${ostore_app_user}.OST_X FOR
  ${ostore_schema_owner}.OST_X`, `PUBLIC` → `PUBLIC SYNONYM OST_X FOR ${ostore_schema_owner}.OST_X`; resolve the
  difference through a placeholder computed by the configuration, e.g. `${ostore_synonym_prefix}`, since a script
  cannot branch)
- Modify: `DatabaseProperties` — nested `Oracle(boolean grants, boolean synonyms, @Nullable String schemaOwner,
  @Nullable String appUser, SynonymType synonymType)` with `SynonymType { PRIVATE, PUBLIC }` default `PRIVATE`;
  `grants` or `synonyms` → `schemaOwner` and `appUser` required and validated as identifiers (startup failure
  otherwise)
- Modify: `MigrationConfiguration` — add the optional locations and their placeholders when enabled (Oracle only;
  refuse to start if enabled on PostgreSQL)
- Create (only if needed): new Oracle migration `V1_9_0_00x__…` for any table, index or LOB segment found without its
  tablespace placeholder — check all 40 existing Oracle scripts, including LOB storage and implicit indexes
- Create: `ostore-server/src/test/resources/oracle/init-deployment.sql` (privileged: tablespaces `OSTORE_DATA`,
  `OSTORE_IDX`; users `OSTORE_OWNER` with quota and `CREATE TABLE`, `CREATE ANY SYNONYM`, `CREATE PUBLIC SYNONYM`,
  `DROP PUBLIC SYNONYM`; `OSTORE_APP` with `CREATE SESSION` only)
- Test: `ostore-server/src/test/java/io/github/doriangrelu/ostore/it/OracleDeploymentIT.java` (own container, not the
  shared `OracleIntegrationTest` base, since it needs the privileged init)
- Test: unit test of `DatabaseProperties` validation, alongside the existing property tests
- Modify: `.claude/skills/db-migration/SKILL.md` (a new table must be added to both `R__` scripts),
  `docs/conventions/database.md`, `docs/guide/deploiement.md` (« Oracle à deux comptes » with required privileges and
  the `connection-init-sql` variant), `docs/guide/configuration.md`, ADR-0005

**Interfaces:**
- Produces: `DatabaseProperties.oracle()` and the placeholder map built by a single method reused by Task 4 —
  `public Map<String, String> flywayPlaceholders()` on `DatabaseProperties` (tablespace clauses + owner, app user,
  synonym placeholders), and `public List<String> optionalOracleLocations()` (`classpath:db/optional/oracle/grants`,
  `…/synonyms` as enabled). `MigrationConfiguration` uses both; Task 4 calls them from `render-sql` so placeholder
  resolution has one source.

- [ ] **Step 1: Write the failing tests** — unit: `should_refuse_grants_without_owner_and_app_user`,
  `should_refuse_an_owner_that_is_not_an_identifier` (`ostore owner`, `"X"`, `a;b`). IT `OracleDeploymentIT`, one
  application start per case (owner migrates via `spring.flyway.user`, datasource = `OSTORE_APP`, tablespaces set):
  - `should_place_tables_and_indexes_in_their_tablespaces`: `ALL_TABLES` / `ALL_INDEXES` / `ALL_LOBS` for owner
    `OSTORE_OWNER`: every `OST_%` table (history table excluded) in `OSTORE_DATA`, every index (PK/UK included) in
    `OSTORE_IDX`.
  - `should_serve_the_api_through_private_synonyms`, `…_public_synonyms`: create a bucket, put and read an object,
    open and commit a transaction, all through the app account.
  - `should_serve_the_api_with_current_schema`: no synonyms, grants on, datasource
    `hikari.connection-init-sql=ALTER SESSION SET CURRENT_SCHEMA=OSTORE_OWNER`.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** properties, locations, scripts, and any tablespace migration.
- [ ] **Step 4: Run, expect PASS** (`-Dit.test=OracleDeploymentIT`), then the Oracle ITs and the full verify.
- [ ] **Step 5: Docs and commit** — `feat(ops): deploy Oracle with an owner, an application account and synonyms`,
  `Refs: T7.3`.

### Task 4: `render-sql` command

**Files:**
- Modify: `ostore-server/src/main/java/io/github/doriangrelu/ostore/OStoreApplication.java` (`main`: if `args[0]` is
  `render-sql`, run the command and `System.exit` with its code; otherwise Spring as today)
- Create package `io.github.doriangrelu.ostore.infrastructure.migration.render` (+ `package-info.java`):
  `RenderSqlCommand` (arguments, help, exit code), `RenderOptions` (record), `MigrationScripts` (reads classpath
  scripts in Flyway order, filters by version), `SqlRenderer` (placeholders, history DDL and rows), and one
  `HistoryDialect` per vendor (history table DDL as Flyway creates it, row `INSERT`, repeatable row replace)
- Test: `ostore-server/src/test/java/io/github/doriangrelu/ostore/infrastructure/migration/render/RenderSqlCommandTest.java`
  (unit: arguments, versions, placeholders, help)
- Test: `ostore-server/src/test/java/io/github/doriangrelu/ostore/it/RenderedSqlPostgresIT.java`,
  `RenderedSqlOracleIT.java`, sharing `RenderedSqlScenarios`
- Modify: `README.md` (command), `docs/guide/deploiement.md` (« Appliquer le schéma à part »), ADR-0005 (rendu hors
  ligne, history rows), `docs/conventions/database.md`

**Interfaces:**
- Consumes: `DatabaseProperties.flywayPlaceholders()` and `optionalOracleLocations()` (Task 3) — `RenderOptions`
  builds a `DatabaseProperties` from the command arguments so validation and placeholders are the application's;
  `SchemaValidationStrategy` (Task 2) in the ITs.
- Produces: `static int RenderSqlCommand.run(String[] args, PrintStream out, PrintStream err)` (`0` ok, `2` usage
  error), testable without exiting the JVM.

- [ ] **Step 1: Write the failing unit tests:**
  - `should_print_help_and_fail_without_vendor` → exit 2, stderr contains `--vendor`.
  - `should_refuse_an_invalid_tablespace` (`a;b`) → exit 2.
  - `should_render_every_script_in_flyway_order`: postgresql, no `--from` → output starts with the history `CREATE
    TABLE ost_schema_history`, then `-- V1_0_0_001__bucket_tables.sql` … `-- V1_8_0_006__upload_comments.sql` in
    order, each followed by its history `INSERT`.
  - `should_render_only_after_from`: `--from 1.7.0.006` → first script `V1_8_0_001__upload_tables.sql`, no history
    `CREATE TABLE`; `--from 1.7.0` → first script `V1_7_0_001__transaction_actor_tables.sql`.
  - `should_render_nothing_after_the_latest_version`: `--from 1.8.0.006` → exit 0, only comments.
  - `should_stop_at_to`: `--to 1.1.0.006` → last script `V1_1_0_006__object_comments.sql`.
  - `should_resolve_tablespace_placeholders`: oracle, `--table-tablespace OSTORE_DATA` → no `${` left, `TABLESPACE
    OSTORE_DATA` present; same without the option → no `${`, no `TABLESPACE`.
  - `should_compute_the_checksums_flyway_computes`: for each script, the rendered checksum equals the one Flyway's own
    resolver gives for that resource and placeholders (use Flyway's classes in the test as the oracle; the
    production code may use them too — public API first, internal classes only if none, stated in the report).
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** the command and its classes; `--output` writes a file, default stdout; UTF-8.
- [ ] **Step 4: Run unit tests, expect PASS.**
- [ ] **Step 5: Write the failing ITs** (`RenderedSqlScenarios`, PostgreSQL and Oracle):
  - `should_build_the_same_schema_as_flyway`: database A migrated by Flyway; database B (second schema/user in the same
    container) receives the full rendered SQL applied over JDBC (split on `;` at end of line); compare tables,
    columns, indexes, constraints (JDBC metadata) and history rows (version, script, type, checksum) → equal; then
    start the application on B with `ostore.database.migrate=false` → starts; then `migrate=true` on B → Flyway
    applies nothing.
  - `should_upgrade_incrementally`: B migrated by Flyway to `1.6.0.006`, then rendered `--from 1.6.0.006` applied →
    same comparison with A.
  - Oracle only: `should_render_grants_and_synonyms`: render with `--grants --synonyms --schema-owner … --app-user …`,
    apply as owner, application starts as the app account with `migrate=false`.
  - Oracle only: `should_replace_the_repeatable_history_row_on_re_render`: re-render the repeatables with
    `--synonym-type PUBLIC`, apply → one history row per repeatable script, Flyway validates.
- [ ] **Step 6: Run, expect FAIL** where behaviour is missing; fix; **expect PASS.**
- [ ] **Step 7: Manual check** — `java -jar ostore-server/target/ostore-server-*.jar render-sql --vendor oracle
  --table-tablespace OSTORE_DATA --index-tablespace OSTORE_IDX` prints SQL, starts no web server, exits 0.
- [ ] **Step 8: Docs.**
- [ ] **Step 9: Full verify** — `./mvnw -B -ntp clean verify '-Dit.test=!*OracleIT'
  -Dfailsafe.failIfNoSpecifiedTests=false` (with `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=D:/tmp-uds`), plus
  `-Dit.test='*OracleIT,OracleDeploymentIT'` for the Oracle ones → BUILD SUCCESS.
- [ ] **Step 10: Commit** — `feat(ops): render the migrations as SQL to apply separately`, `Refs: T7.4`.

### Task 5: Milestone documentation

**Files:**
- Modify: `docs/PLAN.md` (M7 row: tranche and proving ITs), `docs/TASKS.md` (section M7, rows T7.1–T7.4 with their
  evidence: IT names and commits), `CLAUDE.md` (commands: `render-sql`; directive: migrations applied by the app or
  rendered, `migrate=false`), `docs/guide/deploiement.md` coherence pass (one path for the operator: render → apply →
  start with `migrate=false` → probes)

**Interfaces:** none.

- [ ] **Step 1:** Update the files; every claim cites a test or a commit.
- [ ] **Step 2:** `./mvnw -B -ntp spotless:check` (Markdown untouched by it, but the build stays green) → SUCCESS.
- [ ] **Step 3: Commit** — `docs(ops): document the M7 operations milestone`, `Refs: T7.5`.
