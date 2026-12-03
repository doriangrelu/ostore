# Console login (T5.4) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** When the console is enabled and security is on, administrators sign in to the console through the OIDC
authorization code flow, call `/api` with their server session protected by CSRF, sign out, and only see the actions
their rights allow.

**Architecture:** The single security chain of `ostore-server` gains, only when `ostore.console.enabled=true` and
security is on, an `oauth2Login` (registration `ostore-console`), sessions created at login, CSRF in SPA mode
(cookie `XSRF-TOKEN`, header `X-XSRF-TOKEN`; Bearer requests are already exempt) and a JSON logout under
`/console/logout`. The session's rights come from the **access token**, checked by the verifier already configured
(JWT or introspection) and read with the same `ClaimRights` as the API. The SPA stays public static files: one
middleware on its API client adds the CSRF header and goes to the login on `401`; a store built from `GET /api/v1/me`
hides the actions.

**Tech Stack:** Spring Security 7 (`oauth2Login`, `csrf.spa()`, `OidcClientInitiatedLogoutSuccessHandler`),
`spring-boot-starter-security-oauth2-client` (Boot-managed), Keycloak Testcontainers, Java `HttpClient` with a cookie
manager for the login flow in tests, Svelte 5 runes, openapi-fetch middleware, Vitest.

**Spec:** `docs/adr/0008-api-authentication.md` §4, clarified 2026-12-03 by the user (form):
- rights from the access token (same rule as §3, both token modes);
- unauthenticated visitor: the SPA redirects to `/oauth2/authorization/ostore-console` on `401`, console files stay
  public;
- the session lasts `server.servlet.session.timeout` of inactivity, rights fixed at login.

## Global Constraints

- Code in English, Javadoc and comments in French, licence header on every new Java file, `package-info.java` for a
  new package.
- Package rules (`PackageConventionTest`, `ArchitectureTest`): `@Configuration` in `infrastructure.config`, security
  helpers in `infrastructure.security`, nothing in the domain depends on Spring.
- Security off, or console disabled: behaviour unchanged (no session, no CSRF, no login routes).
- A Bearer request never gets a session nor an `XSRF-TOKEN` cookie (existing scenario
  `should_not_create_a_session_for_a_token` keeps passing).
- Console enabled + security on without the `ostore-console` registration: startup fails with a message naming the
  missing property (ADR-0008 §4).
- No `npx prettier`; console checks are `npm run generate && npm run check && npm run test`.

## Review Focus

- Login failure at the provider (denied consent, bad state): a `401` problem, never a redirect loop.
- A session request without the CSRF header on `POST`, `PUT`, `DELETE` and on `/console/logout`: `403`.
- Logout when the provider has no `end_session_endpoint`: back to `/console/`, session gone.
- A user whose access token grants no right: `/me` with empty rights, every action hidden, reads refused.
- Expired session during an upload or a dialog: the SPA goes to the login instead of showing an error toast.

---

### Task 1: Server side — login, session, CSRF, logout

**Files:**
- Modify: `ostore-server/pom.xml` (`spring-boot-starter-security-oauth2-client`)
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/config/ConsoleLogin.java`
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/security/AccessTokenRights.java`
- Create: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/security/JsonRedirectStrategy.java`
- Modify: `ostore-server/src/main/java/io/github/doriangrelu/ostore/infrastructure/config/SecurityConfiguration.java`
- Modify: `ostore-server/src/main/java/io/github/doriangrelu/ostore/api/rest/mapper/IdentityDtoMapper.java` (name of an
  OIDC user: `preferred_username`)
- Modify: `ostore-server/src/test/resources/keycloak/ostore-realm.json` (client `ostore-console`, confidential,
  standard flow, PKCE S256, default scopes `ostore.read ostore.write ostore.admin`; user `console-admin` / password
  `console-admin` with email, first and last name, email verified)
- Create: `ostore-server/src/test/java/io/github/doriangrelu/ostore/it/support/ConsoleBrowser.java` (Java `HttpClient`,
  `CookieManager`, follows redirects; `login(user, password)` posts Keycloak's login form, `get/send(method, path,
  body, withCsrf)`, `cookie(name)`)
- Create: `ostore-server/src/test/java/io/github/doriangrelu/ostore/it/ConsoleLoginPostgresIT.java`
- Test: `ostore-server/src/test/java/io/github/doriangrelu/ostore/infrastructure/config/ConsoleLoginTest.java`

**Interfaces:**
- Produces: `ConsoleLogin.configure(HttpSecurity, ClaimRights, SecurityProperties, ObjectProvider<ClientRegistrationRepository>, ObjectProvider<JwtDecoder>, ObjectProvider<OpaqueTokenIntrospector>, AuthenticationEntryPoint)`,
  called by `SecurityConfiguration` when `ostore.console.enabled` is true and security is on.
- Produces: `AccessTokenRights implements OAuth2UserService<OidcUserRequest, OidcUser>`: delegates to
  `OidcUserService`, reads the access token's claims (JWT decode or introspection), returns a `DefaultOidcUser` whose
  authorities are `ClaimRights.authoritiesOf(claims)` only.
- Produces: `POST /console/logout` (CSRF header required) answers `200 {"redirect": "<url>"}`: the provider's end
  session URL with `post_logout_redirect_uri={baseUrl}/console/`, or `/console/` without one.
- Produces (for Task 2): cookie `XSRF-TOKEN` (not HttpOnly) on every session response; `/oauth2/authorization/ostore-console`
  starts the login; login success goes to `/console/`.

- [ ] **Step 1: Write the failing tests**
  - `ConsoleLoginPostgresIT` (security on, JWT mode, console enabled, registration from the container):
    - `should_sign_in_with_the_authorization_code`: login → lands on `/console/`; `GET /api/v1/me` → name
      `console-admin`, `securityEnabled` true, rights `[READ, WRITE, ADMIN]` (the ID token has no `scope` claim:
      rights can only come from the access token); a session cookie is set; `XSRF-TOKEN` cookie present.
    - `should_require_the_csrf_token_with_a_session`: after login, `POST /api/v1/buckets` without header → `403`
      `ACCESS_DENIED` problem; with `X-XSRF-TOKEN` → `201`.
    - `should_answer_401_without_a_session`: no login, `GET /api/v1/buckets` → `401` problem (no redirect).
    - `should_sign_out`: `POST /console/logout` with header → `200`, `redirect` contains the provider's logout
      endpoint and `post_logout_redirect_uri`; then `GET /api/v1/me` → `401`.
    - `should_keep_tokens_stateless`: Bearer `POST /api/v1/buckets` without CSRF → `201`, no `Set-Cookie`.
  - `ConsoleLoginTest`: no `ClientRegistrationRepository` or no `ostore-console` registration →
    `IllegalStateException` naming `spring.security.oauth2.client.registration.ostore-console`.
- [ ] **Step 2: Run them** — `./mvnw -B -ntp verify -pl ostore-server -Dtest=ConsoleLoginTest '-Dit.test=ConsoleLoginPostgresIT' -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false`.
  Expected: FAIL (classes missing / `/oauth2/authorization/ostore-console` answers `401`).
- [ ] **Step 3: Implement** the files above. `csrf(csrf -> csrf.spa())`; the cookie is written on session responses
  (load the deferred token for requests without `Authorization`); sessions `IF_REQUIRED`; `oauth2Login` with
  `loginPage("/oauth2/authorization/ostore-console")` (no generated login page),
  `defaultSuccessUrl("/console/", true)`, `failureHandler(new AuthenticationEntryPointFailureHandler(entryPoint))`,
  PKCE on the confidential client (`OAuth2AuthorizationRequestCustomizers.withPkce()`); logout on
  `POST /console/logout` with `OidcClientInitiatedLogoutSuccessHandler` and `JsonRedirectStrategy`.
- [ ] **Step 4: Run them** — same command. Expected: PASS. Then all `Security*IT` and `ConsolePostgresIT`: PASS.
- [ ] **Step 5: Docs** — ADR-0008 §4 clarifications (the three answers, JSON logout); `docs/guide/configuration.md`
  (registration, `server.servlet.session.timeout`); `docs/console.md` (sign-in setup, warning updated).
- [ ] **Step 6: Commit** — `feat(security): sign in to the console with OIDC` (`Refs: T5.4`), push both remotes.

### Task 2: Console — sign-in state, CSRF header, rights

**Files:**
- Modify: `ostore-console/src/main/frontend/src/lib/api/client.ts` (middleware: `X-XSRF-TOKEN` from the cookie on
  non-GET/HEAD; `401` → `location.assign('/oauth2/authorization/ostore-console')`)
- Create: `ostore-console/src/main/frontend/src/lib/rights.ts` + `rights.test.ts` (`allows(rights, needed)`, implied
  rights: ADMIN ⊇ WRITE ⊇ READ, mirrors `AccessRight.withImplied`)
- Create: `ostore-console/src/main/frontend/src/lib/identity.svelte.ts` (loads `/api/v1/me` once; `identity.can(right)`)
- Create: `ostore-console/src/main/frontend/src/lib/components/user-menu.svelte` (name + sign-out: `fetch POST
  /console/logout` with the CSRF header, then `location.assign(redirect)`; shown only when `securityEnabled`)
- Modify: `routes/+layout.svelte` (render pages once the identity is loaded), `app-sidebar.svelte` (Drivers: ADMIN),
  buckets pages (create, delete, storage card: ADMIN), object page and its dialogs (upload, replace, copy, delete:
  WRITE; blob location card: ADMIN), transaction page (commit, rollback, extend: WRITE), i18n (en, fr).

- [ ] **Step 1: Write the failing test** — `rights.test.ts`: `allows(['READ'], 'WRITE')` false;
  `allows(['ADMIN'], 'READ')` true; `allows([], 'READ')` false; `allows(['WRITE'], 'WRITE')` true.
- [ ] **Step 2: Run** `npm run test` — Expected: FAIL (module missing).
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run** `npm run generate && npm run check && npm run test` — Expected: no error, tests PASS; then
  `./mvnw -B -ntp clean verify '-Dit.test=!*OracleIT' -Dfailsafe.failIfNoSpecifiedTests=false` green.
- [ ] **Step 5: Manual check** in the browser pane against the Keycloak of the tests' realm: sign in as
  `console-admin`, upload, sign out; a reader sees no write action.
- [ ] **Step 6: Commit** — `feat(console): sign in, sign out and hide actions by rights` (`Refs: T5.4`), push both
  remotes, CI green, T5.4 ✅ in `docs/TASKS.md`.
