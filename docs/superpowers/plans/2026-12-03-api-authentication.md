# API Authentication (T5.2, T5.3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Protect the OStore JSON API with OAuth2 (JWT or opaque tokens) and three global rights, switchable off.

**Architecture:** Spring Security resource server configured in `api.rest.security` (it needs `ApiPaths`, and
ArchUnit only lets `api.rest` use the contract). Rights come from a configurable claim, the same converter serving JWT
and introspection. 401/403 go out as `ProblemDetail` with an `ErrorCode`. The console (T5.4) is out of scope: its
static files stay public, its API calls get 401 until T5.4.

**Tech Stack:** Spring Boot 4.1.1, Spring Security (resource server), Testcontainers 2.0.5,
`com.github.dasniko:testcontainers-keycloak` 4.4.0 (Keycloak 26).

**Spec:** [ADR-0008](../../adr/0008-api-authentication.md)

## Global Constraints

- `ostore.security.enabled` defaults to `true`; `false` = today's open API, with a startup warning.
- `server.address` default: `0.0.0.0` when security is on, `127.0.0.1` when off; an explicit value always wins.
- `ostore.security.token-type`: `jwt` (default) or `opaque`; endpoints and credentials only through Spring Boot's
  `spring.security.oauth2.resourceserver.jwt.*` / `opaquetoken.*`.
- Rights cumulative: `ADMIN ⊃ WRITE ⊃ READ`. Claim `ostore.security.authorities.claim` (default `scope`, dotted path
  such as `realm_access.roles`, value = space-separated string or array); values `read|write|admin` default
  `ostore.read`, `ostore.write`, `ostore.admin`.
- Route rights: READ = `GET` on buckets, bucket objects, objects, content, transactions; WRITE = object writes and
  transaction operations; ADMIN = bucket create/delete, `GET|PUT /buckets/{name}/storage`, `/drivers/**`,
  `/layouts`, `GET /objects/{id}/storage`. `GET /api/v1/me`: authenticated only. Public: `/v3/api-docs/**`,
  `/console/**`. Anything else under `/api/**`: denied (`ADMIN` not enough — deny by default).
- Error codes `UNAUTHENTICATED(401)`, `ACCESS_DENIED(403)`; `WWW-Authenticate: Bearer …` kept on 401.
- Stateless for bearer calls (no session created).
- Code in English, Javadoc and comments in French, `package-info.java` with the license header for each new
  package, Conventional Commits in English with `Refs: T5.n`.
- No new dependency beyond: `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`, and in test
  `testcontainers-keycloak` 4.4.0 (justified in the pom: not managed by Spring Boot; if its admin-client
  dependencies clash with Spring Boot 4 / Jackson 3, replace it by a `GenericContainer` on
  `quay.io/keycloak/keycloak:26.4` with `start-dev --import-realm`, and say so in the commit).

## Review Focus

1. Startup with security on and no issuer/introspection URI → must fail with a message naming the missing property,
   not boot an open API. Test: `SecurityConfigurationTest.should_refuse_to_start_without_a_token_source` (Task 1).
2. A token whose claim is missing, or a string instead of an array, or a nested path absent (`realm_access` missing)
   → no rights, never an exception. Test: `ClaimAuthoritiesTest` (Task 2).
3. Path matching around trailing slashes and encoded names (`/api/v1/buckets/x/` , `%2F`) must not bypass a rule →
   deny by default covers it. Test: `should_deny_an_unmapped_api_route` (Task 2).
4. Existing ITs (security off) keep passing unchanged; `ostore.security.enabled=false` must not create the Boot
   default user/password chain. Covered by the full `verify` and by `should_stay_open_when_security_is_disabled`
   (Task 1).
5. Bearer calls must not create an HTTP session (cluster, memory). Test: assert no `Set-Cookie` on an authenticated
   call (Task 1).

---

### Task 1: Resource server, switch, listen address, 401 (T5.2)

**Files:**
- Modify: `ostore-server/pom.xml` (starters security + oauth2-resource-server; test `testcontainers-keycloak`),
  root `pom.xml` (`testcontainers-keycloak.version` property + dependencyManagement)
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/properties/SecurityProperties.java`
- Create package `ostore-server/src/main/java/io/github/doriangrelu/ostore/api/rest/security/`:
  `ApiSecurityConfiguration.java`, `ProblemAuthenticationEntryPoint.java`, `ProblemAccessDeniedHandler.java`,
  `package-info.java`
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/config/ListenAddressEnvironmentPostProcessor.java`
  + registration in `ostore-server/src/main/resources/META-INF/spring.factories`
- Modify: `ostore-contract/.../constant/ErrorCode.java` (`UNAUTHENTICATED(401)`, `ACCESS_DENIED(403)`)
- Modify: `ostore-server/src/main/resources/application.yml` (drop `server.address`, add `ostore.security` block
  commented in French)
- Modify: `it/support/IntegrationTest.java` (`ostore.security.enabled=false`), `OpenApiIT`, `ConsolePostgresIT`
  if they don't extend it
- Create: `it/support/KeycloakContainerSupport.java` (singleton container, realm `ostore` + realm `other`),
  `src/test/resources/keycloak/ostore-realm.json`, `src/test/resources/keycloak/other-realm.json`
- Create: `it/scenario/SecurityScenarios.java`, `it/SecurityJwtPostgresIT.java`, `it/SecurityOpaquePostgresIT.java`,
  `it/SecurityDisabledPostgresIT.java`
- Create: `ostore-server/src/test/java/io/github/doriangrelu/ostore/api/rest/security/SecurityConfigurationTest.java`
  (`ApplicationContextRunner`, no Docker)
- Modify: `it/client/OStoreRestClient.java`, `ObjectRestClient.java`, `TransactionRestClient.java`: extra
  constructor `(String baseUrl, @Nullable String bearerToken)`; scenario helpers `rest(token)`.

**Interfaces:**
- Produces: `record SecurityProperties(boolean enabled, TokenType tokenType, Authorities authorities)` bound to
  `ostore.security`, `enum TokenType { JWT, OPAQUE }`,
  `record Authorities(String claim, String read, String write, String admin)` with the defaults above.
- Produces: `KeycloakContainerSupport.token(String clientId)` → access token (client credentials) from realm
  `ostore`; `tokenFromOtherRealm()`; `issuerUri()`, `introspectionUri()`, introspection client
  `ostore-server`/`secret`.
- Realm `ostore` clients (confidential, service accounts on, secret = client id): `ostore-reader`
  (scope `ostore.read`), `ostore-writer` (`ostore.write`), `ostore-admin` (`ostore.admin`, and realm role
  `ostore-admin`), `ostore-nobody` (no ostore scope), `ostore-server` (introspection). Optional client scopes
  `ostore.read|write|admin` assigned as default scopes of the matching client so `scope` carries them.

- [ ] **Step 1: Write the failing tests** — `SecurityScenarios` (default methods, `@Test`):
  - `should_refuse_a_call_without_token`: `GET /api/v1/buckets` without token → status 401, code `UNAUTHENTICATED`,
    header `WWW-Authenticate` starts with `Bearer`.
  - `should_refuse_a_token_from_another_issuer`: token of realm `other` → 401 `UNAUTHENTICATED`.
  - `should_accept_a_valid_token`: `ostore-admin` lists buckets → 200, response has no `Set-Cookie`.
  - `should_serve_the_openapi_description_without_token`: `GET /v3/api-docs` → 200.
  - `SecurityJwtPostgresIT` and `SecurityOpaquePostgresIT` implement `SecurityScenarios` with
    `ostore.security.token-type` = `jwt` / `opaque` and the Boot properties from `KeycloakContainerSupport`.
  - `SecurityDisabledPostgresIT.should_stay_open_when_security_is_disabled`: no token, create + list bucket → 201/200.
  - `SecurityConfigurationTest.should_refuse_to_start_without_a_token_source`: context with security on, type `jwt`,
    no issuer/jwk-set URI → startup failure whose message contains
    `spring.security.oauth2.resourceserver.jwt.issuer-uri`; same for `opaque` with `introspection-uri`.
  - `SecurityConfigurationTest.should_listen_on_all_interfaces_only_when_secured`: post-processor → `0.0.0.0` when on,
    `127.0.0.1` when off, explicit `server.address` untouched.
- [ ] **Step 2: Run them, expect failures**
  `./mvnw -B -ntp -pl ostore-server verify -Dit.test='Security*IT' -Dtest=SecurityConfigurationTest -Dsurefire.failIfNoSpecifiedTests=false`
  (with `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=D:/tmp-uds`) → compilation or assertion failures.
- [ ] **Step 3: Implement.** `ApiSecurityConfiguration` declares one `SecurityFilterChain`:
  security off → `permitAll`, CSRF off, no form/basic login, warn log once
  (`"Security disabled (ostore.security.enabled=false): API open to anyone who reaches it"`);
  security on → `oauth2ResourceServer` (`jwt` or `opaqueToken` by `tokenType`), `SessionCreationPolicy.STATELESS`
  for `/api/**`, CSRF off for bearer requests, entry point and denied handler writing `ProblemDetail`
  (`application/problem+json`, property `code`) while keeping the `WWW-Authenticate` header of
  `BearerTokenAuthenticationEntryPoint`. Missing token source → `IllegalStateException` naming the property, thrown
  at configuration time. In this task every `/api/**` route only requires authentication (rights come in Task 2).
- [ ] **Step 4: Run the Step 2 command → PASS**, then the full verify
  `./mvnw -B -ntp clean verify '-Dit.test=!*OracleIT' -Dfailsafe.failIfNoSpecifiedTests=false` → BUILD SUCCESS.
- [ ] **Step 5: Demo and docs touched by this step**: `run-demo.sh` gets `--ostore.security.enabled=false`; README /
  guide lines that say "not authenticated before M5" become "switch: `ostore.security.enabled`" (full guide in T5.5).
- [ ] **Step 6: Commit** `feat(security): authenticate API calls with OAuth2 tokens` (`Refs: T5.2`), push origin +
  the mirror, CI green, mark T5.2 ✅ with its evidence.

### Task 2: Global rights, route rules, `GET /api/v1/me` (T5.3)

**Files:**
- Create in `api/rest/security/`: `ClaimAuthorities.java` (claim map → rights), `ApiAuthorizationRules.java`
  (route table), JWT and opaque converters wired in `ApiSecurityConfiguration`
- Contract: `constant/ApiPaths.ME = API_V1 + "/me"`, `api/IdentityApi.java` (`@GetMapping(ApiPaths.ME)
  IdentityResponse me()`), `dto/IdentityResponse(String name, boolean securityEnabled, Set<Right> rights)`,
  `dto/Right { READ, WRITE, ADMIN }`
- Server: `api/rest/controller/IdentityController implements IdentityApi`
- OpenAPI: `ProblemDetailOpenApiCustomizer` (or a sibling `SecurityOpenApiCustomizer`) adds the `bearer` security
  scheme, global requirement, 401/403 responses on every operation; regenerate
  `ostore-console/src/main/frontend/openapi/ostore.json` (`OSTORE_OPENAPI_UPDATE=true`, `OpenApiIT`)
- Tests: `api/rest/security/ClaimAuthoritiesTest.java` (unit, pure combinatorial rule — ADR-0011 allows it),
  `SecurityScenarios` extended, `it/SecurityRolesClaimPostgresIT.java`
  (`ostore.security.authorities.claim=realm_access.roles`, `admin=ostore-admin`)

**Interfaces:**
- Consumes: `SecurityProperties.Authorities`, `KeycloakContainerSupport.token(clientId)` (Task 1).
- Produces: `ClaimAuthorities.rightsOf(Map<String, Object> claims) → Set<Right>` (expanded with the hierarchy:
  admin → {ADMIN, WRITE, READ}); authorities named `RIGHT_READ|RIGHT_WRITE|RIGHT_ADMIN`.
  `IdentityResponse` consumed by the console in T5.4.

- [ ] **Step 1: Write the failing tests**
  - `ClaimAuthoritiesTest`: `scope="ostore.read other"` → {READ}; `scope=["ostore.write"]` → {WRITE, READ};
    `realm_access={roles:[ostore-admin]}` with claim `realm_access.roles` → {ADMIN, WRITE, READ}; claim missing,
    `realm_access` missing, claim is a number → {}.
  - `SecurityScenarios`:
    - `should_let_a_reader_only_read`: reader lists buckets 200; creates a bucket → 403 `ACCESS_DENIED`; uploads an
      object → 403.
    - `should_let_a_writer_write_objects_but_not_buckets`: writer uploads, replaces, deletes an object and
      commits a transaction → 2xx; creates a bucket → 403; `GET /api/v1/drivers` → 403.
    - `should_reserve_operations_details_to_administrators`: reader `GET /api/v1/objects/{id}/storage` → 403, admin → 200;
      reader `GET /buckets/{name}/storage` → 403.
    - `should_deny_a_token_without_ostore_rights`: `ostore-nobody` lists buckets → 403; `GET /api/v1/me` → 200 with
      `rights` empty.
    - `should_tell_who_is_calling`: admin `GET /api/v1/me` → `securityEnabled=true`, rights {READ, WRITE, ADMIN},
      `name` = client's service account name.
    - `should_deny_an_unmapped_api_route`: admin `GET /api/v1/unknown` → 403 (not 404).
  - `SecurityDisabledPostgresIT.should_grant_every_right_when_security_is_disabled`: `/me` →
    `securityEnabled=false`, name `anonymous`, all rights.
  - `SecurityRolesClaimPostgresIT`: admin via realm role creates a bucket → 201; reader (no role) → 403.
- [ ] **Step 2: Run** the Task 1 command plus `-Dtest=ClaimAuthoritiesTest` → failures.
- [ ] **Step 3: Implement** the route table in `ApiAuthorizationRules` as `authorizeHttpRequests` matchers built from
  `ApiPaths` constants (method + pattern), ending with `/api/**` → `denyAll()`; `ClaimAuthorities` reads the dotted
  path, accepts string (split on spaces) or collection, ignores anything else; `IdentityController` reads
  `SecurityContextHolder` (anonymous/all rights when security is off).
- [ ] **Step 4: Regenerate OpenAPI**, run the full verify → BUILD SUCCESS; `npm run check` in
  `ostore-console/src/main/frontend` stays green with the new types.
- [ ] **Step 5: Update ADR-0019 note** (Drivers page now admin-only), `docs/console.md` warning, `TASKS.md` T5.3.
- [ ] **Step 6: Commit** `feat(security): grant read, write and admin rights from the token` (`Refs: T5.3`;
  contract change is additive: no `!`), push both remotes, CI green, T5.3 ✅.
