# Admin, Messages and Captcha Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add GitHub-only admin login, an in-browser content editor, Message Me with an admin inbox, and Cloudflare Turnstile gating of email, phone and Message Me.

**Architecture:** The Ktor app gains an `auth` package (sessions, captcha cookie, GitHub and Turnstile clients behind interfaces), message and session tables, and admin and message routes under `/api`. Contact details are filled into responses server-side only for verified viewers (captcha cookie or admin session). The React SPA gains a session context, a Turnstile widget, a Message Me page and lazily loaded admin screens.

**Tech Stack:** Existing: Kotlin 2.5, Ktor 3.6.2, Exposed, Flyway, Testcontainers, ktor-openapi; React 18, TypeScript, Vitest, Playwright. New: `ktor-client-core` and `ktor-client-cio` 3.6.2 (main), `ktor-client-mock` 3.6.2 (test). No new frontend dependencies.

**Spec:** `docs/superpowers/specs/2026-12-10-admin-messages-captcha-design.md` (read it first; it builds on `docs/superpowers/specs/2026-12-05-foundation-public-site-design.md`). The original brief is `initial.md` in the repo root; it contains the owner's real email, so never commit it or copy values from it into the repo.

## Global Constraints

- Defaults: captcha pass lasts 24 hours; admin session ends after 12 hours idle or 7 days absolute; Message Me allows 5 messages per hour per client address; subject at most 200 characters, body at most 5,000.
- GitHub login allows exactly one numeric GitHub user id (`ADMIN_GITHUB_ID`). There are no passwords and no development back door.
- The database stores only the SHA-256 hash of the session token. Cookie flags: `HttpOnly`, `SameSite=Lax`, `Path=/`, and `Secure` when `SITE_URL` is https.
- Every non-GET/HEAD/OPTIONS request under `/api` must carry an `Origin` header equal to the origin of `SITE_URL`; otherwise 403 `{error:"forbidden"}`.
- The captcha pass cookie is `captcha_pass`: an expiry timestamp plus an HMAC-SHA256 signature keyed with `COOKIE_SECRET`.
- Email and phone appear in a response only when the captcha cookie is valid or an admin session exists. Responses for `/api/userinfo` and `/api/resumes/current/*` send `Cache-Control: private, no-store` and `Vary: Cookie`. The prerendered HTML and meta tags never contain contact values.
- CSP gains `https://challenges.cloudflare.com` for `script-src`, `frame-src` and `connect-src`; nothing else is loosened.
- Placeholders `{{email}}` and `{{phone}}` are filled in resumes, bio and summary. Unverified viewers get the text `Verify to view`.
- A save is rejected (422) if any public text contains the literal email or phone (phone compared by digits only), evaluated against the values after the same save.
- Message text is always rendered as plain text. Project URLs must be `http` or `https`.
- Errors keep the `{error, message}` shape. Added statuses: 401 no session, 403 wrong origin or captcha not passed, 422 validation (adds `fields`), 429 rate limit.
- A missing config group switches that feature off and the public site still runs: no GitHub settings means no login; no Turnstile settings means contact details stay hidden; a missing or under-32-byte `COOKIE_SECRET` disables both.
- Never log email, phone, message bodies or tokens.
- Backend tests: `cd backend && ./gradlew test`. Frontend tests: `cd frontend && npm test`. Route changes require regenerating the OpenAPI snapshot: `cd backend && UPDATE_OPENAPI_SNAPSHOT=1 ./gradlew test --tests '*OpenApiTest'` then `cd frontend && npm run gen:api`; commit both files.

## Notes on the spec (rulings)

- `GET /api/auth/me` returns `{ loggedIn, loginEnabled }` and omits the optional `login` name, because the GitHub login is not stored. The frontend needs `loginEnabled` to hide "Login" when it is off.
- The ETag and 304 handling from A is removed from the resume endpoints, because the spec makes those responses `private, no-store`.
- `{{ email }}` (spaces inside the braces) is accepted as well as `{{email}}`.
- An update body with no recognised fields returns 422 with `fields: {"_": "No fields to update."}`.
- All message fields are trimmed (outer whitespace only) before validation and storage.
- The message rate limit counts only messages that pass validation.

## Review Focus

1. A message whose name, subject or body contains `<script>` or markdown renders as literal text in the inbox, and is stored verbatim. (Tasks 9, 16)
2. The leak guard catches the literal email in a different case, and a phone written in a different format, in any public field. (Task 10)
3. Garbage session or captcha cookies, and a missing or foreign `Origin`, give 401, 403 or "unverified", never 500. (Tasks 2, 5, 6)
4. GitHub or Turnstile being down or slow returns a clean error within the client timeout, not a hang or a 500. (Tasks 4, 6, 7)
5. Empty, partial, oversized or duplicate-slug update bodies are rejected with field messages and change nothing. (Task 10)

---

### Task 1: Auth and captcha settings in AppConfig

**Files:**
- Modify: `backend/src/main/kotlin/dev/dukecvar/prosite/AppConfig.kt`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/AppConfigTest.kt`

**Interfaces:**
- Produces: new `AppConfig` constructor properties, all defaulted so existing constructor calls still compile:
  `adminGithubId: Long? = null`, `githubClientId: String? = null`, `githubClientSecret: String? = null`, `turnstileSiteKey: String? = null`, `turnstileSecretKey: String? = null`, `cookieSecret: String? = null`, `clientIpHeader: String = "X-Forwarded-For"`, `githubWebBase: String = "https://github.com"`, `githubApiBase: String = "https://api.github.com"`, `turnstileVerifyUrl: String = "https://challenges.cloudflare.com/turnstile/v0/siteverify"`.
  Derived: `val siteOrigin: String` (scheme://host[:port] of `siteUrl`), `val secureCookies: Boolean` (siteUrl starts with `https://`), `val cookieSecretBytes: ByteArray?` (UTF-8 bytes, null when missing or under 32 bytes), `val loginEnabled: Boolean`, `val captchaEnabled: Boolean`.
  Env names: `ADMIN_GITHUB_ID`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY`, `COOKIE_SECRET`, `CLIENT_IP_HEADER`, `GITHUB_WEB_BASE`, `GITHUB_API_BASE`, `TURNSTILE_VERIFY_URL`. Blank values count as unset.

- [ ] **Step 1: Write the failing tests** in `AppConfigTest`
  - `ADMIN_GITHUB_ID=abc` throws `IllegalStateException` whose message contains `ADMIN_GITHUB_ID` and `abc`.
  - With only `DB_URL`: `loginEnabled == false`, `captchaEnabled == false`, `clientIpHeader == "X-Forwarded-For"`.
  - With all of `ADMIN_GITHUB_ID=4242, GITHUB_CLIENT_ID, GITHUB_CLIENT_SECRET` and a 32-character `COOKIE_SECRET`: `loginEnabled == true`; with a 31-character secret: `loginEnabled == false` and `captchaEnabled == false` even when the Turnstile keys are set.
  - Turnstile keys plus a valid secret: `captchaEnabled == true`; only the site key: false.
  - `siteOrigin` is `https://dukecvar.dev` for `SITE_URL=https://dukecvar.dev/` and `http://localhost:8080` for `http://localhost:8080/x`; `secureCookies` is false for the latter.
- [ ] **Step 2: Run** `cd backend && ./gradlew test --tests '*AppConfigTest'`. Expected: FAIL (unresolved properties).
- [ ] **Step 3: Implement** the properties above in `AppConfig` and read them in `fromEnv` (blank to null; a malformed `ADMIN_GITHUB_ID` fails fast with a message naming the variable, like the existing `PORT` check).
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `git add -A backend && git commit -m "feat(config): admin login and captcha settings"`

---

### Task 2: Auth primitives (tokens, captcha pass, rate limiter)

**Files:**
- Create: `backend/src/main/kotlin/dev/dukecvar/prosite/auth/Tokens.kt`, `auth/CaptchaPass.kt`, `auth/RateLimiter.kt`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/auth/AuthPrimitivesTest.kt`

**Interfaces:**
- Produces:
  - `fun randomToken(bytes: Int = 32): String` (base64url, no padding, from `SecureRandom`), `fun sha256Hex(s: String): String`, `fun s256Challenge(verifier: String): String` (base64url SHA-256 of the verifier, no padding, per RFC 7636).
  - `class CaptchaPass(secret: ByteArray)` with `fun issue(now: Instant): String` (value is `<expiryEpochSeconds>.<base64url HMAC-SHA256>`), `fun isValid(value: String?, now: Instant): Boolean`, `companion object { val LIFETIME: Duration = Duration.ofHours(24) }`. `isValid` never throws and uses a constant-time comparison.
  - `class RateLimiter(limit: Int, window: Duration)` with `fun tryAcquire(key: String, now: Instant): Boolean` (sliding window, thread-safe, drops stale keys so memory stays bounded).

- [ ] **Step 1: Write the failing tests**
  - `s256Challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk") == "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"` (RFC 7636 appendix B vector).
  - `randomToken()` twice gives different values, each 43 characters, matching `[A-Za-z0-9_-]+`.
  - `CaptchaPass`: a freshly issued value is valid at `now` and at `now + 23h59m`; invalid at `now + 24h`; flipping one character of the signature, changing the expiry digits, or using a pass issued under another secret is invalid; each of `null`, `""`, `"abc"`, `"123."`, `".abc"`, `"notanumber.sig"`, a 10,000-character string returns false without throwing.
  - `RateLimiter(5, 1h)`: five `tryAcquire("a", t)` are true, the sixth false; `"b"` is independent; at `t + 1h + 1s` the key `"a"` acquires again.
- [ ] **Step 2: Run** `./gradlew test --tests '*AuthPrimitivesTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** the three files per the interfaces above.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(auth): token helpers, captcha pass cookie value, rate limiter`

---

### Task 3: Sessions and messages in the database

**Files:**
- Create: `backend/src/main/resources/db/migration/V3__admin.sql`, `backend/src/main/kotlin/dev/dukecvar/prosite/auth/SessionStore.kt`, `db/ExposedSessionStore.kt`, `db/MessageStore.kt`
- Modify: `db/Tables.kt`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/db/SessionStoreTest.kt`, `db/MessageStoreTest.kt` (Testcontainers, same container pattern as `ContentRepositoryTest`)

**Interfaces:**
- Produces:
  - Tables `admin_sessions(token_hash text primary key, created_at timestamptz not null, last_seen_at timestamptz not null, expires_at timestamptz not null)` and `messages(id serial primary key, from_name text not null, from_email text not null, subject text not null, body text not null, read boolean not null default false, created_at timestamptz not null default now())` with an index on `messages(created_at desc)`. Exposed objects `AdminSessionsTable`, `MessagesTable`.
  - `interface SessionStore { fun create(now: Instant): String; fun validate(token: String, now: Instant): Boolean; fun delete(token: String) }` and `object SessionTimings { val IDLE = Duration.ofHours(12); val ABSOLUTE = Duration.ofDays(7) }`. `create` returns the raw token (`randomToken()`), stores only `sha256Hex(token)`, sets `expires_at = now + ABSOLUTE`. `validate` returns false and deletes the row when `now >= expires_at` or `now - last_seen_at > IDLE`; otherwise sets `last_seen_at = now` and returns true. It also deletes all expired rows opportunistically. `class ExposedSessionStore(db: Database) : SessionStore`.
  - `data class MessageRow(val id: Int, val fromName: String, val fromEmail: String, val subject: String, val body: String, val read: Boolean, val createdAt: Instant)`; `interface MessageStore { fun add(fromName: String, fromEmail: String, subject: String, body: String, now: Instant): MessageRow; fun list(): List<MessageRow> /* newest first */; fun get(id: Int): MessageRow?; fun setRead(id: Int, read: Boolean): MessageRow?; fun delete(id: Int): Boolean; fun unreadCount(): Int }`; `class ExposedMessageStore(db: Database) : MessageStore`.

- [ ] **Step 1: Write the failing tests**
  - Session: `create` then `validate` at the same instant is true; the raw token is not present anywhere in `admin_sessions` (query the table, assert no column equals the raw token); a second `validate` at `now + 11h` is true and extends idle, then at `now + 11h + 11h` is still true; at `+13h` since the last use it is false and the row is gone; a session used every 11 hours is false at `created + 7d`; `delete` makes `validate` false; `validate("garbage", now)` is false.
  - Messages: `add` returns a row with `read == false`; `list` is newest first; `setRead(id, true)` flips it and `unreadCount` drops; `setRead(999999, true)` is null; `delete` returns true then false; a body containing `<script>alert(1)</script>` and a 5,000-character body round-trip verbatim.
  - Both test classes delete their rows in `@AfterTest`.
- [ ] **Step 2: Run** `./gradlew test --tests '*SessionStoreTest' --tests '*MessageStoreTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** the migration, tables and stores per the interfaces.
- [ ] **Step 4: Run** the same command plus `*ContentRepositoryTest`. Expected: PASS (V3 applies on top of V1 and V2).
- [ ] **Step 5: Commit** `feat(db): admin sessions and messages tables with stores`

---

### Task 4: GitHub and Turnstile clients

**Files:**
- Modify: `backend/build.gradle.kts` (add `implementation("io.ktor:ktor-client-core:$ktorVersion")`, `implementation("io.ktor:ktor-client-cio:$ktorVersion")`, `testImplementation("io.ktor:ktor-client-mock:$ktorVersion")`)
- Create: `backend/src/main/kotlin/dev/dukecvar/prosite/auth/GitHubClient.kt`, `auth/Turnstile.kt`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/auth/ExternalClientsTest.kt` (Ktor `MockEngine`)

**Interfaces:**
- Produces:
  - `interface GitHubClient { fun authorizeUrl(state: String, codeChallenge: String): String; suspend fun exchange(code: String, codeVerifier: String): Long? }`; `class KtorGitHubClient(config: AppConfig, http: HttpClient) : GitHubClient`. `authorizeUrl` is `${githubWebBase}/login/oauth/authorize` with query `client_id`, `redirect_uri` (`${siteUrl without trailing slash}/api/auth/github/callback`), `state`, `code_challenge`, `code_challenge_method=S256` (all URL-encoded). `exchange` POSTs a form (`client_id`, `client_secret`, `code`, `redirect_uri`, `code_verifier`) to `${githubWebBase}/login/oauth/access_token` with `Accept: application/json`, then GETs `${githubApiBase}/user` with `Authorization: Bearer <token>`, `Accept: application/vnd.github+json` and a `User-Agent`; it returns the numeric `id`, or null on any non-200, error body, missing field, malformed JSON or exception (except coroutine cancellation, which is rethrown). The access token is never logged or returned.
  - `interface TurnstileVerifier { suspend fun verify(token: String, remoteIp: String?): Boolean }`; `class KtorTurnstileVerifier(config: AppConfig, http: HttpClient) : TurnstileVerifier` POSTing a form (`secret`, `response`, and `remoteip` when known) to `turnstileVerifyUrl` and returning the JSON `success` flag; any failure returns false.
  - `fun defaultHttpClient(): HttpClient` (CIO engine, `HttpTimeout` with request timeout 5,000 ms and connect timeout 3,000 ms).

- [ ] **Step 1: Write the failing tests** (a `MockEngine` handler records requests)
  - `authorizeUrl` contains `client_id=cid`, the encoded callback `redirect_uri`, `code_challenge_method=S256`, and starts with the configured `githubWebBase`.
  - Happy path: the token request is a POST with all five form fields and `Accept: application/json`; the user request carries `Bearer tok123` and a non-empty `User-Agent`; result is `4242L`.
  - Returns null for: token endpoint 500; token response `{"error":"bad_verification_code"}`; user endpoint 401; user JSON without `id`; non-JSON body; the engine throwing an `IOException`.
  - Turnstile: success JSON gives true and the form has `secret`, `response`, `remoteip`; `{"success":false}`, a 500, and an `IOException` give false; with `remoteIp = null` there is no `remoteip` field.
- [ ] **Step 2: Run** `./gradlew test --tests '*ExternalClientsTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the interfaces; parse with `kotlinx.serialization.json`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(auth): GitHub OAuth and Turnstile clients`

---

### Task 5: Service wiring, test support and request plumbing

**Files:**
- Modify: `backend/src/main/kotlin/dev/dukecvar/prosite/ContentService.kt` (the `Services` class), `Main.kt`, `web/Module.kt`, `web/Dtos.kt`
- Create: `web/Access.kt`, `web/OriginGuard.kt`, `web/ClientIp.kt`, `backend/src/test/kotlin/dev/dukecvar/prosite/TestSupport.kt`
- Modify (tests): `web/ApiRoutesTest.kt` (remove the `testServices` helper; it moves to `TestSupport.kt`)
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/web/AccessTest.kt`

**Interfaces:**
- Consumes: everything from Tasks 1 to 4.
- Produces:
  - `class Services(val content: ContentService, val config: AppConfig, val sessions: SessionStore, val messages: MessageStore, val github: GitHubClient, val turnstile: TurnstileVerifier, val messageLimiter: RateLimiter = RateLimiter(5, Duration.ofHours(1)), val clock: Clock = Clock.systemUTC())` with `val captchaPass: CaptchaPass? = config.cookieSecretBytes?.let(::CaptchaPass)`. `Main.kt` wires `ExposedSessionStore`, `ExposedMessageStore`, `KtorGitHubClient` and `KtorTurnstileVerifier` over one `defaultHttpClient()`.
  - Constants `SESSION_COOKIE = "session"`, `CAPTCHA_COOKIE = "captcha_pass"`, `OAUTH_COOKIE = "oauth_state"`.
  - `data class Viewer(val admin: Boolean, val verified: Boolean)` and `fun Services.viewer(call: ApplicationCall): Viewer`. `admin` is true only when `config.loginEnabled` and the session cookie validates; `verified = admin || (config.captchaEnabled && captchaPass.isValid(cookie, now))`. It never throws on any cookie value.
  - `suspend fun RoutingContext.requireAdmin(services: Services): Boolean`: when not admin it responds 401 `ErrorDto("unauthorized", "Login required")` and returns false.
  - `fun ApplicationCall.clientIp(config: AppConfig): String`: takes `config.clientIpHeader`; for a comma-separated list uses the last non-blank entry; falls back to the connection's remote host.
  - `fun Application.originGuard(config: AppConfig)`: for non-GET/HEAD/OPTIONS requests whose path starts with `/api`, responds 403 `ErrorDto("forbidden", "Cross-origin request blocked")` and stops the pipeline unless `Origin` equals `config.siteOrigin`. Installed in `module` before routing.
  - `ErrorDto` plus new DTOs in `Dtos.kt`: `StatusDto(val status: String)`, `MeDto(val loggedIn: Boolean, val loginEnabled: Boolean)`, `ValidationErrorDto(val error: String, val message: String, val fields: Map<String, String>)`.
  - `StatusPages` maps `BadRequestException` and `ContentTransformationException` to 400 `ErrorDto("bad_request", "Invalid request body")`.
  - `TestSupport.kt`: `class MutableClock(var instant: Instant = Instant.parse("2026-12-10T12:00:00Z")) : Clock()`; in-memory `FakeSessionStore`, `FakeMessageStore` (implementing the real interfaces, honoring the same expiry rules via `SessionTimings`); `FakeGitHub(var userId: Long? = 4242, var fail: Boolean = false)` (records the last `state`/verifier; `authorizeUrl` returns `https://github.test/authorize?state=<state>`); `FakeTurnstile(var ok: Boolean = true)` (records the last token and ip); `fun testConfig(env: Map<String, String> = emptyMap(), without: Set<String> = emptySet()): AppConfig` built from `DB_URL`, `ADMIN_GITHUB_ID=4242`, `GITHUB_CLIENT_ID=cid`, `GITHUB_CLIENT_SECRET=csecret`, `TURNSTILE_SITE_KEY=site-key`, `TURNSTILE_SECRET_KEY=tsecret`, `COOKIE_SECRET` (a fixed 40-character string) merged with `env` minus `without`; `fun testServices(repo: ContentRepository = FakeRepo(), config: AppConfig = testConfig(), sessions: FakeSessionStore = FakeSessionStore(), messages: FakeMessageStore = FakeMessageStore(), github: FakeGitHub = FakeGitHub(), turnstile: FakeTurnstile = FakeTurnstile(), clock: MutableClock = MutableClock()): Services` (existing calls `testServices()` and `testServices(repo)` keep working); helpers `fun Services.newAdminToken(): String`, `fun Services.newCaptchaCookie(): String`, `fun HttpRequestBuilder.withCookies(vararg pairs: Pair<String, String>)`, `fun HttpRequestBuilder.sameOrigin(config: AppConfig)` (sets `Origin`).

- [ ] **Step 1: Write the failing tests** in `AccessTest` using a throwaway route that echoes `viewer`:
  - No cookies: `Viewer(false, false)`. Valid session cookie: `Viewer(true, true)`. Valid captcha cookie: `Viewer(false, true)`.
  - Garbage cookie values (`session=zzz`, `captcha_pass=abc.def`, `captcha_pass=` and a 5,000-character value) give `Viewer(false, false)` and status 200.
  - An expired session (advance `MutableClock` 13 hours) gives `Viewer(false, false)`. With `without = setOf("GITHUB_CLIENT_ID")` a valid session cookie gives `admin == false`. With `without = setOf("TURNSTILE_SECRET_KEY")` a valid captcha cookie gives `verified == false`.
  - Origin guard: a POST to `/api/anything` with no `Origin`, with `Origin: https://evil.example`, and with `Origin: https://dukecvar.dev.evil.example` each return 403 with `error == "forbidden"`; with `Origin: https://dukecvar.dev` it reaches the route (404 JSON from the catch-all is fine); GET without `Origin` is not blocked; a POST to a non-`/api` path is not blocked.
  - `clientIp`: header `X-Forwarded-For: 1.1.1.1, 2.2.2.2` gives `2.2.2.2`; with `CLIENT_IP_HEADER=CF-Connecting-IP` and that header set gives its value; header absent falls back to a non-empty string.
  - A malformed JSON body posted to a route that reads a body yields 400 `bad_request` (add the check to Task 7's route test if no route reads a body yet; here use the throwaway route).
- [ ] **Step 2: Run** `./gradlew test --tests '*AccessTest'`. Expected: FAIL (compilation).
- [ ] **Step 3: Implement** the interfaces above; update the other existing tests only as far as needed to compile (they already call `testServices`).
- [ ] **Step 4: Run** `./gradlew test`. Expected: PASS (full backend suite).
- [ ] **Step 5: Commit** `feat(web): service wiring, viewer resolution, origin guard, test support`

---

### Task 6: GitHub login, session and logout routes

**Files:**
- Create: `backend/src/main/kotlin/dev/dukecvar/prosite/web/AuthRoutes.kt`
- Modify: `web/ApiRoutes.kt` (call `authRoutes(services)` inside `route("/api")` before the `{...}` catch-all)
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/web/AuthRoutesTest.kt`
- Regenerate: `frontend/src/api/openapi.json` and `frontend/src/api/schema.d.ts`

**Interfaces:**
- Consumes: `Services.github`, `Services.sessions`, `viewer`, cookie constants, `randomToken`, `s256Challenge`, `MeDto`, `StatusDto`.
- Produces: `fun Route.authRoutes(services: Services)` registering, all documented in ktor-openapi like the existing routes:
  - `GET /auth/github/start`: when `!config.loginEnabled`, 404 `ErrorDto("login_disabled", ...)`. Otherwise sets `oauth_state` = `<state>.<verifier>` (both `randomToken()`; `HttpOnly`, `SameSite=Lax`, `Path=/api/auth`, max age 600 s, `Secure` per config) and redirects (302) to `github.authorizeUrl(state, s256Challenge(verifier))`.
  - `GET /auth/github/callback?code&state`: missing or mismatching `state` against the cookie, or a missing cookie or code, gives 400 `ErrorDto("invalid_state", ...)`. The oauth cookie is cleared in every outcome. `exchange(code, verifier)` returning null gives 502 `ErrorDto("login_failed", ...)`. An id different from `adminGithubId` gives 403 with a small HTML page containing "Not authorized" and a link to `/`, and creates no session. A match creates a session, sets `session` (`HttpOnly`, `SameSite=Lax`, `Path=/`, `Secure` per config, max age 7 days) and redirects 302 to `/`.
  - `GET /auth/me`: `MeDto(loggedIn = viewer.admin, loginEnabled = config.loginEnabled)`.
  - `POST /auth/logout`: deletes the session row for the cookie (if any), clears the cookie, returns 200 `StatusDto("ok")`; works (and returns 200) when no cookie is present.

- [ ] **Step 1: Write the failing tests** (use `createClient { followRedirects = false }`)
  - `start` redirects to `https://github.test/authorize?state=...`, sets an `oauth_state` cookie with `HttpOnly` and `SameSite=Lax`; with `without = setOf("GITHUB_CLIENT_SECRET")` it is 404 `login_disabled` and sets no cookie.
  - Full happy path: call `start`, copy the cookie and the `state`, call `callback?code=c&state=<state>` with that cookie: 302 to `/`, a `session` cookie with `HttpOnly` and `SameSite=Lax`, `FakeGitHub` received the verifier from the cookie, and `GET /api/auth/me` with that session cookie returns `{"loggedIn":true,"loginEnabled":true}`.
  - The `session` cookie value is not equal to the stored row key (the store keeps a hash): assert `FakeSessionStore` has no entry whose key equals the raw token.
  - `callback` with a wrong `state`, with no cookie, and with no `code` each give 400 `invalid_state` and no `session` cookie. `FakeGitHub(userId = 999)` gives 403 with "Not authorized" and no `session` cookie. `FakeGitHub(fail = true)` (returns null) gives 502 `login_failed` and no `session` cookie. The oauth cookie is cleared (`Max-Age=0`) in each case.
  - `me` with no cookie, with a garbage `session` cookie, and after advancing the clock 13 hours all give `loggedIn == false`; with `without = setOf("ADMIN_GITHUB_ID")` it gives `loginEnabled == false`.
  - `logout`: with `sameOrigin` and a valid session, 200, the cookie is cleared, and `me` with the old cookie afterwards gives `loggedIn == false` (the server-side row is gone); without `Origin` it is 403 and the session survives; with no cookie it is still 200.
- [ ] **Step 2: Run** `./gradlew test --tests '*AuthRoutesTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** `authRoutes`; use Ktor `Cookie` response API with `extensions = mapOf("SameSite" to "Lax")`.
- [ ] **Step 4: Run** `./gradlew test --tests '*AuthRoutesTest'`, then regenerate the OpenAPI snapshot and `schema.d.ts` (see Global Constraints) and run `./gradlew test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(auth): GitHub login, me and logout routes`

---

### Task 7: Captcha verification and CSP

**Files:**
- Create: `backend/src/main/kotlin/dev/dukecvar/prosite/web/CaptchaRoutes.kt`
- Modify: `web/ApiRoutes.kt` (call `captchaRoutes(services)` before the catch-all), `web/SecurityHeaders.kt`, `web/Dtos.kt`
- Modify (tests): `web/SecurityHeadersTest.kt`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/web/CaptchaRoutesTest.kt`
- Regenerate: OpenAPI snapshot and `schema.d.ts`

**Interfaces:**
- Produces: `@Serializable data class CaptchaVerifyDto(val token: String)`; `fun Route.captchaRoutes(services: Services)` with `POST /captcha/verify`. Disabled (`!config.captchaEnabled`) gives 404 `ErrorDto("captcha_disabled", ...)`. A blank token gives 422 `ValidationErrorDto("validation", ..., {"token": "..."})`. `turnstile.verify(token, call.clientIp(config))` false gives 403 `ErrorDto("captcha_failed", ...)`. Success sets `captcha_pass` = `captchaPass.issue(now)` (`HttpOnly`, `SameSite=Lax`, `Path=/`, max age 86,400 s, `Secure` per config) and returns 200 `StatusDto("ok")`.
- CSP becomes exactly: `default-src 'self'; script-src 'self' https://challenges.cloudflare.com; frame-src https://challenges.cloudflare.com; connect-src 'self' https://challenges.cloudflare.com; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'`.

- [ ] **Step 1: Write the failing tests**
  - Happy path with `sameOrigin`: 200, `Set-Cookie` has `captcha_pass`, `HttpOnly`, `SameSite=Lax`, `Max-Age=86400`; `FakeTurnstile` saw the token and the client IP from `X-Forwarded-For`. The cookie then makes `viewer.verified` true (checked via `Services.viewer` in a throwaway call or via Task 8's userinfo once available; here assert `captchaPass.isValid`).
  - `FakeTurnstile(ok = false)` gives 403 `captcha_failed` and no cookie. Blank token gives 422 with `fields.token`. Malformed JSON gives 400. No `Origin` gives 403 `forbidden`. With `without = setOf("TURNSTILE_SITE_KEY")` it is 404 `captcha_disabled`.
  - Turnstile outage: a `FakeTurnstile` that throws `IOException` yields 403 `captcha_failed` and not 500 (the verifier contract is "false on failure"; the fake may return false, and the route must additionally catch exceptions other than cancellation).
  - `SecurityHeadersTest` expects the new CSP string on the same three responses it checks today.
- [ ] **Step 2: Run** `./gradlew test --tests '*CaptchaRoutesTest' --tests '*SecurityHeadersTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** the route and the CSP constant.
- [ ] **Step 4: Run** those tests, regenerate the OpenAPI snapshot and `schema.d.ts`, then `./gradlew test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(captcha): Turnstile verification route and CSP`

---

### Task 8: Gate contact details and fill placeholders

**Files:**
- Create: `backend/src/main/kotlin/dev/dukecvar/prosite/Placeholders.kt`
- Modify: `ContentService.kt`, `web/Dtos.kt`, `web/ApiRoutes.kt`, `web/MetaInjector.kt` (only if needed to keep prerender unverified)
- Modify (tests): `web/ApiRoutesTest.kt` (cache and ETag assertions), `web/MetaInjectorTest.kt`/`SpaRoutesTest.kt` only if they break
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/PlaceholdersTest.kt`, `web/ContactGatingTest.kt`
- Regenerate: OpenAPI snapshot and `schema.d.ts`

**Interfaces:**
- Produces:
  - `object Placeholders { const val HIDDEN = "Verify to view"; fun fill(text: String, email: String?, phone: String?): String }` replacing `{{email}}` and `{{phone}}` (case-sensitive names, optional spaces inside the braces) with the value, or `HIDDEN` when the value is null.
  - `@Serializable data class ContactDto(val email: String, val phone: String)`; `UserInfoDto` gains `val contact: ContactDto?` and `val captchaSiteKey: String?`.
  - `ContentService.userInfo(revealContact: Boolean = false): UserInfoDto?` and `ContentService.resume(type: ResumeType, revealContact: Boolean = false): ResumeDto?`. Bio, summary and resume text are passed through `Placeholders.fill`. `contact` is non-null only when `revealContact`. The cache keeps the raw rows; substitution is per request. `captchaSiteKey` is set in the route layer: `config.turnstileSiteKey` when `config.captchaEnabled`, else null.
  - `GET /api/userinfo` and `GET /api/resumes/current/{brief,full}` call the service with `viewer.verified` and always send `Cache-Control: private, no-store` and `Vary: Cookie`. The ETag/304 code is deleted.
  - `MetaInjector` keeps calling `content.userInfo()` (unverified), so prerendered HTML never contains contact values or the literal `{{email}}`.

- [ ] **Step 1: Write the failing tests**
  - `PlaceholdersTest`: `fill("Mail {{email}} or {{ phone }}", "a@b.co", "555")` gives `"Mail a@b.co or 555"`; with nulls gives `"Mail Verify to view or Verify to view"`; text without placeholders is unchanged; `{{EMAIL}}` and `{{emailx}}` are left alone.
  - `ContactGatingTest` (seed the `FakeRepo` bio with `Reach me: {{email}}` and the brief resume with `Phone {{phone}}`): without cookies, `/api/userinfo` has `"contact":null`, the bio contains `Verify to view`, and the body contains neither the repo email nor phone; with a valid captcha cookie it has `contact.email`/`contact.phone` and the bio contains the real email; with an admin session the same; with a tampered captcha cookie it is unverified; the resume responses are filled the same way.
  - Headers: every `/api/userinfo` and `/api/resumes/current/brief` response (404 excluded) has `Cache-Control: private, no-store` and `Vary` containing `Cookie`, for unverified and verified viewers; no `ETag` header.
  - `captchaSiteKey` equals `site-key` by default and is `null` with `without = setOf("TURNSTILE_SECRET_KEY")`.
  - The prerendered `/about` HTML (via `MetaInjector`) never contains the repo email or phone, even when the request carries a valid captcha cookie, and does not contain `{{email}}`.
  - Update `ApiRoutesTest`: replace the ETag/`public, max-age=300` assertions with the `private, no-store` ones and delete the 304 tests.
- [ ] **Step 2: Run** `./gradlew test --tests '*PlaceholdersTest' --tests '*ContactGatingTest' --tests '*ApiRoutesTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the interfaces; rename nothing else.
- [ ] **Step 4: Run** those tests, regenerate OpenAPI snapshot and `schema.d.ts`, then `./gradlew test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(content): contact details for verified viewers, placeholders, no-store`

---

### Task 9: Message Me and the admin inbox endpoints

**Files:**
- Create: `backend/src/main/kotlin/dev/dukecvar/prosite/web/MessageRoutes.kt`
- Modify: `web/Dtos.kt`, `web/ApiRoutes.kt` (call `messageRoutes(services)` before the catch-all)
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/web/MessageRoutesTest.kt`
- Regenerate: OpenAPI snapshot and `schema.d.ts`

**Interfaces:**
- Produces DTOs: `MessageInputDto(val fromName: String, val fromEmail: String, val subject: String, val body: String)`, `MessageDto(val id: Int, val fromName: String, val fromEmail: String, val subject: String, val body: String, val read: Boolean, val createdAt: String)` (ISO instant), `MessagesDto(val messages: List<MessageDto>, val unread: Int)`, `MessageReadDto(val read: Boolean)`.
- Produces `fun Route.messageRoutes(services: Services)`:
  - `POST /messages` (public route, verified viewers only): not verified gives 403 `ErrorDto("captcha_required", ...)`. Trims all fields. Validation (422 `ValidationErrorDto`, field keys `fromName`, `fromEmail`, `subject`, `body`): all non-blank; `fromName` at most 200; `fromEmail` at most 254 and matching `^[^@\s]+@[^@\s]+\.[^@\s]+$`; `subject` at most 200; `body` at most 5,000. Then `messageLimiter.tryAcquire(clientIp, now)` false gives 429 `ErrorDto("rate_limited", ...)`. Success stores the row verbatim and returns 201 `StatusDto("sent")`.
  - Admin only (`requireAdmin` first, 401 otherwise): `GET /messages` returns `MessagesDto` newest first; `GET /messages/{id}` returns `MessageDto` or 404; `POST /messages/{id}` with `MessageReadDto` returns the updated `MessageDto` or 404; `DELETE /messages/{id}` returns 204 or 404. A non-integer `{id}` gives 404 `ErrorDto("not_found", ...)`.

- [ ] **Step 1: Write the failing tests** (all writes use `sameOrigin`)
  - Not verified: 403 `captcha_required`; nothing stored. Verified by captcha cookie: 201, one stored row. Verified by admin session: 201.
  - Validation: each of blank name, blank subject, blank body, email `not-an-email`, `a@b`, a 201-character subject, a 5,001-character body gives 422 with that field key, stores nothing and does not consume the rate limit (five invalid posts followed by five valid ones all succeed).
  - Rate limit: the sixth valid post from the same `X-Forwarded-For` gives 429 `rate_limited`; a different address still succeeds; after advancing the clock 61 minutes it succeeds again.
  - Plain text: posting `{"fromName":"<b>x</b>","subject":"<script>alert(1)</script>","body":"**bold** <img src=x onerror=alert(1)>", ...}` stores and returns those exact strings in `GET /messages/{id}`.
  - Admin endpoints: with no cookie, a garbage cookie and a captcha-only cookie, `GET /api/messages`, `GET /api/messages/1`, `POST /api/messages/1` and `DELETE /api/messages/1` are 401. With an admin session: the list shows `unread` equal to the number of unread rows; `POST /api/messages/{id}` with `{"read":true}` lowers `unread`; `DELETE` gives 204 then 404; `GET /api/messages/abc` and `/api/messages/9999` are 404.
  - Writes without `Origin` are 403 (spot-check `POST /api/messages` and `DELETE /api/messages/1`).
- [ ] **Step 2: Run** `./gradlew test --tests '*MessageRoutesTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** the routes and DTOs.
- [ ] **Step 4: Run** the test, regenerate the OpenAPI snapshot and `schema.d.ts`, then `./gradlew test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(messages): Message Me endpoint and admin inbox endpoints`

---

### Task 10: Admin content read and update

**Files:**
- Create: `backend/src/main/kotlin/dev/dukecvar/prosite/ContentValidator.kt`, `web/AdminRoutes.kt`
- Modify: `db/ContentRepository.kt`, `ContentService.kt`, `web/Dtos.kt`, `web/ApiRoutes.kt` (call `adminRoutes(services)` before the catch-all), `backend/src/test/.../web/ApiRoutesTest.kt` (`FakeRepo` implements `apply`)
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/ContentValidatorTest.kt`, `web/AdminRoutesTest.kt`, `db/ContentRepositoryTest.kt` (new `apply` cases)
- Regenerate: OpenAPI snapshot and `schema.d.ts`

**Interfaces:**
- Produces DTOs:
  - `AdminContentDto(name: String, titles: List<String>, location: String, bioMd: String, summaryMd: String, linkedinUrl: String, githubUrl: String, email: String, phone: String, projects: List<ProjectDto>, masterResumeMd: String, briefResumeMd: String, fullResumeMd: String)`.
  - `UserInfoUpdateDto` with the same field names, all nullable and defaulting to null (`projects` is `List<ProjectDto>?`).
- Repository: `data class ProfilePatch(name, titles, location, bioMd, summaryMd, linkedinUrl, githubUrl, email, phone)` (all nullable) and `data class ContentUpdate(val profile: ProfilePatch, val projects: List<ProjectRow>?, val resumes: Map<ResumeType, String>)`; `ContentRepository.apply(update: ContentUpdate)` runs in one transaction: patches the profile row, replaces all projects (`sort_order` = list index), and for each resume inserts a new current row and sets `is_current = false` on the previous current row of that type. `ExposedContentRepository` implements it.
- `ContentValidator.validate(current: AdminContentDto, update: UserInfoUpdateDto): Map<String, String>` (field key to message; empty map means valid). Rules, keyed by field name: `name` 1 to 200 characters; `titles` 1 to 10 entries, each 1 to 200; `location` 1 to 200; `linkedinUrl` and `githubUrl` `http`/`https` URLs up to 500; `email` matching the message-email pattern, up to 254; `phone` with at least 7 digits and up to 50 characters; markdown fields at most 200,000 characters; `projects` at most 50, each with slug matching `^[a-z0-9]+(-[a-z0-9]+)*$` (unique, key `projects`), name 1 to 200, description at most 5,000, url null or an `http`/`https` URL; no field present gives `{"_": "No fields to update."}`. Leak guard: after merging the update over `current`, `bioMd`, `summaryMd`, `masterResumeMd`, `briefResumeMd`, `fullResumeMd` and each project description are checked; a text containing the merged email (case-insensitive) or whose digits-only form contains the merged phone's digits (when the phone has at least 7 digits) gets the message "Contains your email address; use {{email}}" (or `{{phone}}`) under that field's key (`projects` for project descriptions).
- `ContentService.adminContent(): AdminContentDto?` (reads the repository directly, no cache) and `ContentService.update(update: UserInfoUpdateDto): UpdateResult` where `sealed interface UpdateResult { data object Saved; data class Invalid(val fields: Map<String, String>) }`; it validates against the current content, applies, and calls `invalidate()`.
- Routes (admin only via `requireAdmin`): `GET /admin/content` returns `AdminContentDto` (unfilled placeholders, real email and phone; `Cache-Control: no-store`); `POST /userinfo` returns 200 `StatusDto("saved")` or 422 `ValidationErrorDto("validation", "Some fields are invalid", fields)`.

- [ ] **Step 1: Write the failing tests**
  - `ContentValidatorTest`: the field rules above, one test per rule group; leak guard: with email `me@example.com`, a bio `Mail ME@Example.COM` is rejected under `bioMd`; with phone `+1 (555) 010-0199`, a resume containing `555.010.0199`, `5550100199`, and `+1 555 010 0199` is rejected, while `{{phone}}` is accepted; changing the email to an address already present in the saved bio is rejected under `bioMd`; a phone with 6 digits is rejected by the phone rule; duplicate slugs rejected; slug `Bad Slug` rejected; project URL `javascript:alert(1)` rejected; an all-null update gives the `_` message.
  - `AdminRoutesTest`: 401 for no cookie, garbage cookie and captcha-only cookie on both endpoints; `GET /api/admin/content` returns the repo email and phone and `{{email}}` verbatim; `POST /api/userinfo` with `{"location":"Denver"}` returns 200 and a later `GET /api/userinfo` shows it (cache invalidated); invalid input returns 422 with `fields` and the stored content is unchanged; `{}` gives 422; an `Origin`-less POST gives 403; a 200,001-character `briefResumeMd` gives 422.
  - `ContentRepositoryTest.apply`: after saving a new brief the previous brief row has `is_current = false`, exactly one current brief exists, and `currentResume(brief)` returns the new text; `replaceProjects` with two rows orders them by list index and removes the old ones; a profile patch with only `location` leaves other columns untouched; an `apply` whose project insert fails (duplicate slug) rolls back the profile change. Clean up with the existing `@AfterTest` pattern and restore seeded rows.
- [ ] **Step 2: Run** `./gradlew test --tests '*ContentValidatorTest' --tests '*AdminRoutesTest' --tests '*ContentRepositoryTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** validator, repository `apply`, service methods and routes.
- [ ] **Step 4: Run** those tests, regenerate OpenAPI snapshot and `schema.d.ts`, then `./gradlew test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin): content read and update with validation and leak guard`

---

### Task 11: Session context, API client and navigation

**Files:**
- Modify: `frontend/src/api/client.ts`, `layout/Shell.tsx`, `layout/SidePanel.tsx`, `layout/NavMenu.tsx`, `layout/navItems.ts`, `layout/layout.css`, `pages/testUtils.tsx`
- Create: `frontend/src/session/SessionContext.tsx`
- Modify (tests): `api/client.test.ts`, `layout/NavMenu.test.tsx`, `layout/Shell.test.tsx`
- Test: `frontend/src/session/SessionContext.test.tsx`, `layout/navItems.test.ts`

**Interfaces:**
- Produces in `client.ts` (types come from `schema.d.ts`: `Me`, `AdminContent`, `UserInfoUpdate`, `Message`, `MessageList`, `MessageInput`): `ApiError` gains `readonly fields: Record<string, string>` (constructor `new ApiError(status, code, message, fields = {})`, filled from a `fields` object in the error body); `fetchMe(): Promise<Me>`, `verifyCaptcha(token: string): Promise<void>`, `logout(): Promise<void>`, `sendMessage(input: MessageInput): Promise<void>`, `fetchAdminContent(): Promise<AdminContent>`, `saveUserInfo(update: UserInfoUpdate): Promise<void>`, `fetchMessages(): Promise<MessageList>`, `fetchMessage(id: number): Promise<Message>`, `setMessageRead(id: number, read: boolean): Promise<Message>`, `deleteMessage(id: number): Promise<void>`. Writes use `fetch` with `method`, `Content-Type: application/json` and a JSON body (same-origin cookies and the `Origin` header are sent by the browser).
- Produces `SessionContext.tsx`: `interface Session { me: Me; unread: number; refreshInfo(): Promise<void>; refreshMe(): Promise<void>; refreshUnread(): Promise<void> }`, `SessionContext`, `useSession(): Session`, and a test helper `SessionProvider`-style value accepted by `renderPage` (extend `testUtils.renderPage` with an optional `session` argument defaulting to a logged-out session with no-op refreshers).
- `Shell` fetches userinfo and `fetchMe()` together (a failed `fetchMe` means logged out, non-fatal), fetches `fetchMessages()` for the unread count when logged in, provides the context, and implements `refreshInfo` as a silent refetch (no loading screen, no remount). Outlet context stays `UserInfo`.
- `NavItem` gains `editTo?: string` (renders a sibling link `(edit)` with `aria-label="Edit <label>"`, for both leaves and parent buttons) and `onSelect?: () => void` (renders a `<button type="button">` instead of a link). `buildNavItems(info, nav: { loggedIn: boolean; loginEnabled: boolean; unread: number; onLogout: () => void })`:
  - Everyone: About; Resume (Brief, Full); Projects (All projects, then each project); Contact (Contact details, `Message me` to `/contact/message`, LinkedIn, GitHub, and Email as a `mailto:` link when `info.contact` exists, else the disabled "Verify to view" entry). A `mailto:` link has no `target` attribute.
  - Logged out and `loginEnabled`: a top-level `Login` link to `/api/auth/github/start` (plain anchor, full page navigation).
  - Logged in: `Brief` and `Full` get `editTo` `/admin/edit/brief` and `/admin/edit/full`; a `Master resume` child to `/admin/edit/master`; the `Projects` and `Contact` parents get `editTo` `/admin/edit/projects` and `/admin/edit/contact`; a top-level `Messages` link to `/admin/messages` with `note` showing `(n)` when `unread > 0`; a top-level `Logout` button calling `onLogout`.
- `SidePanel` shows `(edit)` links after name, titles and location (to `/admin/edit/name`, `/admin/edit/titles`, `/admin/edit/location`) only when logged in. `onLogout` calls `logout()` then `refreshMe()` and `refreshInfo()` and navigates to `/about`.

- [ ] **Step 1: Write the failing tests**
  - `client.test.ts`: a 422 body `{"error":"validation","message":"m","fields":{"name":"too long"}}` becomes `ApiError` with `fields.name === "too long"`; `sendMessage` posts JSON to `/api/messages`; `deleteMessage` uses `DELETE`; `setMessageRead` posts `{"read":true}`; `logout` posts to `/api/auth/logout`.
  - `navItems.test.ts`: logged out with `loginEnabled` shows `Login` (href `/api/auth/github/start`) and no `Logout`, `Messages` or any `editTo`; `loginEnabled: false` hides `Login`; logged in shows `Logout`, `Messages` with note `(3)` when unread is 3 and none when 0, `Master resume`, and every `editTo` listed above; with `info.contact` the Email entry is a `mailto:` link, without it the disabled "Verify to view" entry remains.
  - `NavMenu.test.tsx`: replace the "no Dynamic Resume, Message Me or Login" test with "no Dynamic Resume" and add: an item with `editTo` renders an `Edit Projects` link next to its button; an item with `onSelect` renders a button that calls it on click; the `mailto:` link has no `target`.
  - `Shell.test.tsx`: the existing fetch mocks must also answer `/api/auth/me` (default `{loggedIn:false, loginEnabled:true}`); logged in shows `Logout` and `(edit)` links after the name; `refreshInfo` updates the panel without showing the loading screen; a failing `/api/auth/me` still renders the site.
  - `SessionContext.test.tsx`: `useSession` throws a clear error outside a provider.
- [ ] **Step 2: Run** `cd frontend && npx vitest run src/api src/layout src/session`. Expected: FAIL.
- [ ] **Step 3: Implement** per the interfaces; update `layout.css` with a small `.nav-edit` style; keep the existing hover/keyboard behavior of `NavMenu`.
- [ ] **Step 4: Run** `npm test` and `npx tsc --noEmit`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): session context, api client additions and admin-aware nav`

---

### Task 12: Turnstile widget and verified contact display

**Files:**
- Create: `frontend/src/components/Captcha.tsx`, `frontend/src/components/Captcha.test.tsx`
- Modify: `frontend/src/layout/SidePanel.tsx`, `frontend/src/pages/Contact.tsx`, `frontend/src/pages/Contact.test.tsx`, `frontend/src/pages/testUtils.tsx` (add `contact` and `captchaSiteKey` to the sample userinfo as optional)

**Interfaces:**
- Consumes: `UserInfo.contact` (`{ email, phone } | null`), `UserInfo.captchaSiteKey` (`string | null`), `verifyCaptcha`, `useSession().refreshInfo`.
- Produces: `Captcha({ siteKey, verified, onVerified }: { siteKey: string | null; verified: boolean; onVerified: () => void })`. It renders nothing when `siteKey` is null and not verified; shows "Verified" when `verified`; otherwise loads `https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit` once (a single shared script element), renders the widget with `window.turnstile.render(container, { sitekey, callback })`, and on the callback calls `verifyCaptcha(token)` then `onVerified()`; on a failed `verifyCaptcha` it shows an alert "Verification failed. Please try again." and calls `window.turnstile.reset(widgetId)`; it calls `window.turnstile.remove(widgetId)` on unmount. `SidePanel` puts it in the existing `captcha-slot` with `verified = info.contact != null` and `onVerified = refreshInfo`.
- `Contact` shows `Email: <a href="mailto:...">` and `Phone: <a href="tel:...">` when `info.contact` exists, else the existing "Verify to view" text.

- [ ] **Step 1: Write the failing tests** (stub `window.turnstile = { render: vi.fn(), reset, remove }`, pre-insert a fake loaded script so no network is used)
  - No site key: nothing rendered. Site key set: `render` is called with that `sitekey`. Invoking the captured `callback("tok")` calls `fetch('/api/captcha/verify', POST, {"token":"tok"})` then `onVerified`. A 403 response shows the alert, does not call `onVerified`, and calls `reset`. `verified = true` shows "Verified" and does not call `render`. Unmount calls `remove`.
  - Contact page: with `contact` shows both `mailto:` and `tel:` links and no "Verify to view"; without shows "Verify to view" twice and no links (replace the existing assertions accordingly).
- [ ] **Step 2: Run** `npx vitest run src/components/Captcha.test.tsx src/pages/Contact.test.tsx`. Expected: FAIL.
- [ ] **Step 3: Implement** the component and wire `SidePanel` and `Contact`.
- [ ] **Step 4: Run** `npm test` and `npx tsc --noEmit`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): Turnstile widget and verified contact details`

---

### Task 13: Message Me page

**Files:**
- Create: `frontend/src/pages/MessageMe.tsx`, `frontend/src/pages/MessageMe.test.tsx`
- Modify: `frontend/src/App.tsx` (route `contact/message`)

**Interfaces:**
- Consumes: `sendMessage`, `ApiError.fields`, `useUserInfo().contact`.
- Produces: `MessageMe()` with fields labelled "Your name", "Your email", "Subject", "Message" and a "Send" button. When `info.contact` is null the fields and button are disabled and a status line reads "Verify to send" (the captcha widget is in the side panel). Client checks: required fields and an email pattern equal to the server's, with messages shown beside the field and focus moved to the first invalid field. On success the form is replaced by "Your message has been sent". Server 422 `fields` are shown beside the matching fields; 429 shows "You have sent several messages recently. Please try again later."; any other error shows a generic alert and keeps the form contents.

- [ ] **Step 1: Write the failing tests** (`renderPage` with and without `contact`)
  - Unverified: all inputs and the button are disabled, "Verify to send" is visible, `fetch` is never called.
  - Verified: submitting with an empty form shows required errors and does not call `fetch`; `a@b` shows the email error; a valid form calls `fetch('/api/messages', POST)` with the exact JSON `{fromName, fromEmail, subject, body}` and then shows "Your message has been sent".
  - A 422 response with `fields.subject` shows that text beside Subject and keeps what was typed; 429 shows the rate-limit text; a network failure shows an alert and keeps the form. The button is disabled while the request is in flight (a second click does not send twice).
- [ ] **Step 2: Run** `npx vitest run src/pages/MessageMe.test.tsx`. Expected: FAIL.
- [ ] **Step 3: Implement** the page and the route.
- [ ] **Step 4: Run** `npm test` and `npx tsc --noEmit`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): Message Me page`

---

### Task 14: Admin editing framework and profile and contact editors

**Files:**
- Create: `frontend/src/admin/RequireAdmin.tsx`, `frontend/src/admin/EditPage.tsx`, `frontend/src/admin/FieldsEditor.tsx`, `frontend/src/admin/admin.css`, plus tests `RequireAdmin.test.tsx`, `FieldsEditor.test.tsx`, `EditPage.test.tsx`
- Modify: `frontend/src/App.tsx` (lazy routes `admin/edit/:field` and `admin/messages`, wrapped in `Suspense` and `RequireAdmin`)

**Interfaces:**
- Consumes: `fetchAdminContent`, `saveUserInfo`, `ApiError.fields`, `useSession`.
- Produces:
  - `RequireAdmin({ children })`: renders children when `session.me.loggedIn`, otherwise `<Navigate to="/about" replace />`.
  - `FieldsEditor({ title, fields, initial, onSave }: { title: string; fields: FieldDef[]; initial: Record<string, string>; onSave: (values: Record<string, string>) => Promise<void> })` where `FieldDef = { key: string; label: string; kind: 'text' | 'lines' }` (`lines` is a textarea with one entry per line, used for titles). It has its own Save button; on `ApiError` with `fields` it shows each message beside its field (and `_` messages as an alert); on success it shows "Saved" and calls `refreshInfo()`; the Save button is disabled while saving.
  - `EditPage()` reads `:field` and loads `fetchAdminContent()` once (with `LoadState`). `name`, `titles`, `location` each render one `FieldsEditor` with just that field; `contact` renders `FieldsEditor` for `email`, `phone`, `linkedinUrl`, `githubUrl`; `projects`, `master`, `brief`, `full` render the editors from Task 15 (until then a placeholder component `NotYet` that Task 15 replaces); an unknown field renders the not-found page. Each save sends only its own fields to `saveUserInfo`; `titles` is sent as an array (trimmed, blank lines dropped).

- [ ] **Step 1: Write the failing tests**
  - `RequireAdmin`: logged in renders children; logged out redirects to `/about`.
  - `FieldsEditor`: shows initial values; Save calls `onSave` with the edited values only once per click; a rejected `ApiError` with `fields: { email: "Contains..." }` shows that message beside Email and keeps the typed value; success shows "Saved" and calls `refreshInfo`; no unhandled rejection on a network error (an alert is shown).
  - `EditPage`: `/admin/edit/location` loads and saves `{ location: "Denver" }` only; `/admin/edit/titles` with textarea lines `A`, `B`, blank saves `{ titles: ["A","B"] }`; `/admin/edit/contact` sends the four fields; the email field's value is the real email from `fetchAdminContent`; `/admin/edit/nope` shows the not-found page; a failing load shows the retry state.
- [ ] **Step 2: Run** `npx vitest run src/admin`. Expected: FAIL.
- [ ] **Step 3: Implement**; use `React.lazy` so `src/admin/*` lands in a separate chunk.
- [ ] **Step 4: Run** `npm test`, `npx tsc --noEmit` and `npm run build`; confirm `dist/assets` contains a separate chunk for the admin code (`ls dist/assets | grep -i edit`). Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): admin edit framework with profile and contact editors`

---

### Task 15: Projects and resume editors

**Files:**
- Create: `frontend/src/admin/ProjectsEditor.tsx`, `frontend/src/admin/ResumeEditor.tsx`, tests `ProjectsEditor.test.tsx`, `ResumeEditor.test.tsx`
- Modify: `frontend/src/admin/EditPage.tsx` (replace the `NotYet` placeholder), `frontend/src/admin/admin.css`

**Interfaces:**
- Produces:
  - `ProjectsEditor({ initial, onSave })` with `initial: Project[]` and `onSave: (projects: Project[]) => Promise<void>`. One block per project with Slug, Name, URL (optional) and Description inputs, "Move up", "Move down", "Remove" buttons, and an "Add project" button. Save sends the whole list in the displayed order (blank URL becomes `null`). Server `fields.projects` shows as an alert; success shows "Saved" and calls `refreshInfo()`. An empty list can be saved.
  - `ResumeEditor({ type, initial, onSave })` with `type: 'master' | 'brief' | 'full'`: a textarea, a live preview using the existing `Markdown` component, a reminder line "Use {{email}} and {{phone}} for contact details", and a Save button sending `{ masterResumeMd | briefResumeMd | fullResumeMd }`. Server field errors (for example the leak-guard message) show beside the textarea.

- [ ] **Step 1: Write the failing tests**
  - Projects: initial two projects render in order; "Move down" on the first swaps them in the saved payload; "Remove" drops one; "Add project" appends an empty block; a blank URL is sent as `null`; a 422 `fields.projects` message is visible and the entries are retained; saving an empty list sends `projects: []`.
  - Resume: typing updates the preview; the reminder text is visible; Save for `brief` calls `saveUserInfo({ briefResumeMd })` only; a 422 with `fields.briefResumeMd` shows the message beside the textarea and keeps the text; the preview shows `{{email}}` literally and does not execute `<script>` (rendered via `Markdown`, which already escapes HTML).
  - `EditPage`: `/admin/edit/projects` and `/admin/edit/master` render these editors with data from `fetchAdminContent`.
- [ ] **Step 2: Run** `npx vitest run src/admin`. Expected: FAIL.
- [ ] **Step 3: Implement** the two editors and wire them into `EditPage`.
- [ ] **Step 4: Run** `npm test` and `npx tsc --noEmit`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): projects and resume editors`

---

### Task 16: Messages inbox UI

**Files:**
- Create: `frontend/src/admin/MessagesPage.tsx`, `frontend/src/admin/MessageDetail.tsx`, tests `MessagesPage.test.tsx`, `MessageDetail.test.tsx`
- Modify: `frontend/src/App.tsx` (routes `admin/messages` and `admin/messages/:id`, lazy and inside `RequireAdmin`), `frontend/src/admin/admin.css`

**Interfaces:**
- Consumes: `fetchMessages`, `fetchMessage`, `setMessageRead`, `deleteMessage`, `useSession().refreshUnread`.
- Produces: `MessagesPage()` lists messages newest first (from, subject, received time, with unread rows in bold and an "Unread" label for screen readers) as links to `/admin/messages/:id`, with an empty state "No messages yet." and the `LoadState` retry. `MessageDetail()` shows from name, from email, subject, time and the body as plain text with preserved line breaks (`white-space: pre-wrap`, rendered as a React text node); buttons "Mark as read"/"Mark as unread" (calls `setMessageRead`, updates the button, and calls `refreshUnread`) and "Delete" (asks "Delete this message?" with Confirm and Cancel buttons; Confirm calls `deleteMessage`, calls `refreshUnread` and navigates to the list). Opening an unread message marks it read automatically.

- [ ] **Step 1: Write the failing tests**
  - List: renders rows newest first; unread rows have the `unread` class and "Unread" text; empty state; error and retry.
  - Detail: a body `<script>alert(1)</script> **bold**` appears as literal text (`getByText` finds the exact string, `container.querySelector('script')` is null, no `<strong>`); the sender name `<b>x</b>` is literal; opening an unread message calls `setMessageRead(id, true)` and `refreshUnread`; "Mark as unread" calls it with `false`; Delete shows the confirmation, Cancel does not call `deleteMessage`, Confirm does, then navigates to the list; a 404 on load shows "Message not found."
- [ ] **Step 2: Run** `npx vitest run src/admin/MessagesPage.test.tsx src/admin/MessageDetail.test.tsx`. Expected: FAIL.
- [ ] **Step 3: Implement** the pages and routes.
- [ ] **Step 4: Run** `npm test` and `npx tsc --noEmit`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): admin messages inbox`

---

### Task 17: End-to-end flows, stubs and deploy settings

**Files:**
- Create: `frontend/e2e/stub-server.mjs`, `frontend/e2e/admin.spec.ts`
- Modify: `frontend/playwright.config.ts` (add `webServer` for the stub on port 9099, `reuseExistingServer: true`), `deploy/docker-compose.yml`, `deploy/.env.example`, `.github/workflows/ci.yml` (no change expected; confirm the e2e tests are not part of CI)

**Interfaces:**
- `stub-server.mjs` (plain Node, no dependencies) listens on `localhost:9099` and implements: `GET /login/oauth/authorize` (302 to the given `redirect_uri` with `code=stub` and the same `state`), `POST /login/oauth/access_token` (JSON `{access_token: "stub-token", token_type: "bearer"}`), `GET /user` (JSON `{id: 4242, login: "stub-admin"}`), `POST /turnstile/siteverify` (JSON `{success: true}` for any non-empty `response`, else `{success: false}`).
- `admin.spec.ts` imports `test` from `./csp` (so the CSP tripwire applies) and starts with `test.skip(!process.env.E2E_ADMIN, 'needs backend started with the e2e admin settings (see README)')`. The backend settings for these tests: `ADMIN_GITHUB_ID=4242`, `GITHUB_CLIENT_ID=x`, `GITHUB_CLIENT_SECRET=y`, `TURNSTILE_SITE_KEY=1x00000000000000000000AA`, `TURNSTILE_SECRET_KEY=1x0000000000000000000000000000000AA`, a 32+ character `COOKIE_SECRET`, `SITE_URL=http://localhost:8080`, `GITHUB_WEB_BASE=http://localhost:9099`, `GITHUB_API_BASE=http://localhost:9099`, `TURNSTILE_VERIFY_URL=http://localhost:9099/turnstile/siteverify`.
- `docker-compose.yml` passes `ADMIN_GITHUB_ID`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY`, `COOKIE_SECRET` and `CLIENT_IP_HEADER` to the app as `${NAME:-}` (blank means unset). `.env.example` documents each with a one-line explanation and where to get it (GitHub OAuth app callback `<SITE_URL>/api/auth/github/callback`; Cloudflare Turnstile widget; `COOKIE_SECRET` generated with `openssl rand -hex 32`; `CLIENT_IP_HEADER=CF-Connecting-IP` behind a Cloudflare Tunnel; your numeric GitHub id from `https://api.github.com/users/<login>`).

- [ ] **Step 1: Write the e2e tests** in `admin.spec.ts`:
  - Visitor: the contact page shows "Verify to view"; the widget loads in the side panel (no CSP violation); after the widget passes, the contact page shows `mailto:` and `tel:` links, and a reload keeps them; the raw HTML of `/about` still contains neither.
  - Message Me: after verifying, send a message and see "Your message has been sent".
  - Admin: click "Login", land back on the site as the stub user, see "Logout", `(edit)` links and "Messages (1)"; open the inbox, open the message, see its text, mark it unread, delete it with confirmation; edit the location (save, see it in the panel, then restore the original value in the same test, also in a `finally`); try to save a bio containing the real email and see the field error; log out and see "Login" again; `GET /api/admin/content` then returns 401.
  - A direct visit to `/admin/edit/location` while logged out lands on `/about`.
- [ ] **Step 2: Run** the existing e2e suite against the A-style stack without admin settings: `cd frontend && BASE_URL=http://localhost:8080 npx playwright test`. Expected: the 10 existing tests pass and `admin.spec.ts` is skipped.
- [ ] **Step 3: Implement** the stub server, config and deploy files. Then start Postgres and the backend (`STATIC_DIR=frontend/dist`, `npm run build` first) with the admin settings above, and run `E2E_ADMIN=1 npx playwright test`. Expected: all pass, including the CSP tripwire.
- [ ] **Step 4: Verify the stack** with the real compose file: `docker compose -f deploy/docker-compose.yml up -d --build` (with a `deploy/.env` that sets only `POSTGRES_PASSWORD`), confirm `/api/health` and `/about` respond and that `/api/auth/me` reports `loginEnabled: false`; then `down -v` and delete the temporary `.env`.
- [ ] **Step 5: Commit** `test(e2e): admin, captcha and message flows with GitHub and Turnstile stubs; deploy settings`

---

### Task 18: Documentation

**Files:**
- Modify: `README.md`, `docs/system-diagram.md`, `docs/todo.md`

**Interfaces:** none (documentation only).

- [ ] **Step 1: Update the README** with: the new feature summary; every new environment variable (table: name, purpose, required for, default); how to register the GitHub OAuth app and the Turnstile widget; generating `COOKIE_SECRET`; the `CLIENT_IP_HEADER` guidance for Caddy and for a Cloudflare Tunnel (and the spoofing note: only trust a header your ingress sets); how to run the admin e2e tests (the settings from Task 17 and `E2E_ADMIN=1`); the rule "enter real content through the editor; never put your real email or phone in the repo".
- [ ] **Step 2: Update `docs/system-diagram.md`** with the login sequence (browser, Ktor, GitHub, database session) and the captcha sequence (browser, Turnstile, Ktor, cookie), as Mermaid diagrams matching the existing style.
- [ ] **Step 3: Update `docs/todo.md`**: remove the V3-migration content item and the "confirm the first GitHub Actions run" item (it has passed); add: register the GitHub OAuth app, create the Turnstile widget, generate `COOKIE_SECRET`, set the new variables in `deploy/.env`, log in and enter real name, titles, location, contact details, projects and resumes through the editor, and send yourself a test message.
- [ ] **Step 4: Verify** every command and variable name in the README against the code (`grep` each env name in `AppConfig.kt` and `docker-compose.yml`), and run `./gradlew test` and `npm test` one last time. Expected: PASS.
- [ ] **Step 5: Commit** `docs: admin, captcha and messages setup and diagrams`
