# Foundation and Public Site Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship the read-only public site for dukecvar.dev (Ktor API, React SPA, Postgres, Docker Compose, CI) as sub-project A.

**Architecture:** One Ktor service serves `/api/*`, the built React bundle, and `index.html` with per-route meta tags and a prerendered About body. Postgres holds profile, projects and resumes, loaded by Flyway migrations. Caddy fronts it all in Docker Compose.

**Tech Stack:** JDK 21, Kotlin 2.x, Ktor 3.x, Exposed + HikariCP, Flyway, Testcontainers, `io.github.smiley4:ktor-openapi`, commonmark-java; Vite, React 18, TypeScript, React Router, react-markdown, openapi-typescript, Vitest + React Testing Library, Playwright; Caddy, GitHub Actions, GHCR.

**Spec:** `docs/superpowers/specs/2026-12-05-foundation-public-site-design.md` (read it first; the original brief is `../../../initial.md`).

## Global Constraints

- Repo is a monorepo: `/backend`, `/frontend`, `/deploy`, `/docs`, `README.md`. Kotlin package root is `dev.dukecvar.prosite`.
- Pin exact dependency versions (latest stable at implementation time) in Gradle and `package.json`.
- JVM runs with `-Xmx256m`; the stack must fit a 512 MB box. Only the Caddy container publishes ports; Postgres publishes none.
- Config is environment variables only; `.env.example` documents them; no secrets in the repo.
- API paths: `GET /api/userinfo`, `GET /api/resumes/current/brief`, `GET /api/resumes/current/full`, `GET /api/health`. Errors are always `{ "error", "message" }` JSON.
- `email` and `phone` are never returned by any A endpoint, never rendered in HTML, meta tags or prerender.
- Routes: `/about` (default), `/resume/brief`, `/resume/full`, `/projects`, `/projects/:slug`, `/contact`. Dynamic Resume, Message Me and Login/Edit are not shown in the nav.
- Palette: dark bg `#0f1419`, panel `#151b23`, text `#e6e9ee`, accent `#2dd4bf`; light bg `#f7f8fa`, panel `#ffffff`, text `#1a202c`, accent `#0f766e`. Fonts: Inter (UI/body) and JetBrains Mono (accents), self-hosted, no third-party font requests. Body 16-17px, line-height 1.6, WCAG AA contrast in both themes.
- Left panel is ~280px on desktop; below that breakpoint it becomes a top bar plus drawer. Theme follows `prefers-color-scheme`, toggle persists to localStorage.
- Security headers on every response: CSP, HSTS, `X-Content-Type-Options`.
- CI publishes the image to GHCR on pushes to `main`.

## Review Focus

1. **Email/phone leak:** seeded email and phone must not appear in `/api/userinfo`, injected meta tags, or prerendered About HTML (Task 3, Task 4).
2. **Hostile content in meta injection:** a name, bio or title containing `"`, `<`, `</script>` must not break out of a tag or attribute (Task 4).
3. **Unknown paths:** `/api/nope` returns JSON 404, not `index.html`; `/nope` returns the SPA shell and the app renders its NotFound page; `/..%2f..%2fetc/passwd` never leaves the static dir (Task 4).
4. **Missing resume row:** brief or full absent from the DB returns a 404 `{error,message}`, and the page shows a retry state, not a blank screen (Tasks 3, 8).
5. **Storage blocked:** `localStorage` throwing (private mode) must not crash the theme provider (Task 6).

---

## File Structure

```
backend/
  build.gradle.kts, settings.gradle.kts
  src/main/kotlin/dev/dukecvar/prosite/
    Main.kt              (env -> AppConfig, DB, embeddedServer)
    AppConfig.kt         (env parsing)
    Dtos.kt              (serializable API types)
    db/Database.kt       (Hikari + Flyway + Exposed init)
    db/Tables.kt         (Exposed tables)
    db/ContentRepository.kt
    ContentService.kt    (in-memory cache over repository)
    web/Module.kt        (Application.module: plugins + routes wiring)
    web/ApiRoutes.kt
    web/SecurityHeaders.kt
    web/SpaRoutes.kt     (static files + fallback)
    web/MetaInjector.kt
  src/main/resources/db/migration/V1__schema.sql, V2__seed.sql
  src/test/kotlin/...    (mirrors main)
frontend/
  index.html, vite.config.ts, package.json, playwright.config.ts
  public/img/            (profile.jpg, banner.jpg placeholders), public/fonts/
  src/api/{client.ts,schema.d.ts}
  src/theme/{tokens.css,ThemeProvider.tsx}
  src/layout/{Shell.tsx,SidePanel.tsx,NavMenu.tsx,navItems.ts}
  src/components/{Markdown.tsx,LoadState.tsx}
  src/pages/{About,Resume,Projects,ProjectDetail,Contact,NotFound}.tsx
  src/{App.tsx,main.tsx}
  e2e/smoke.spec.ts
deploy/{docker-compose.yml,Caddyfile,.env.example}
Dockerfile, .github/workflows/ci.yml
docs/system-diagram.md
```

---

### Task 1: Backend scaffold and health endpoint

**Files:**
- Create: `backend/build.gradle.kts`, `backend/settings.gradle.kts`, `AppConfig.kt`, `web/Module.kt`, `web/ApiRoutes.kt`, `Main.kt`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/web/HealthTest.kt`

**Interfaces:**
- Produces: `data class AppConfig(val port: Int, val dbUrl: String, val dbUser: String, val dbPassword: String, val staticDir: String, val siteUrl: String)` with `AppConfig.fromEnv(env: Map<String,String> = System.getenv())` reading `PORT` (default 8080), `DB_URL`, `DB_USER`, `DB_PASSWORD`, `STATIC_DIR` (default `/app/static`), `SITE_URL` (default `https://dukecvar.dev`).
- Produces: `fun Application.module(services: Services)` where `Services` is added in Task 3; for now `fun Application.module()` installs ContentNegotiation (kotlinx JSON), StatusPages (all exceptions -> 500 `ErrorDto("internal","Something went wrong")`), and `apiRoutes()`.

- [ ] **Step 1: Write failing test `HealthTest.health returns ok`**: `testApplication { application { module() }; client.get("/api/health") }` asserts status 200 and body `{"status":"ok"}`.
- [ ] **Step 2: Run** `cd backend && ./gradlew test --tests '*HealthTest*'`. Expected: FAIL (compile error, module undefined).
- [ ] **Step 3: Create the Gradle project** (Kotlin JVM toolchain 21, Ktor server core/netty/content-negotiation/status-pages/kotlinx-json, ktor-server-test-host, kotlin-test) and implement `AppConfig`, `module()`, `GET /api/health`, and `Main.kt` starting Netty on `config.port`. Generate the Gradle wrapper.
- [ ] **Step 4: Run the test.** Expected: PASS.
- [ ] **Step 5: Commit** `backend/` with message `feat(backend): ktor scaffold and health endpoint`.

### Task 2: Schema, seed, repository

**Files:**
- Create: `db/Database.kt`, `db/Tables.kt`, `db/ContentRepository.kt`, `db/migration/V1__schema.sql`, `V2__seed.sql`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/db/ContentRepositoryTest.kt` (Testcontainers `postgres:16-alpine`)

**Interfaces:**
- Produces: `fun connectAndMigrate(cfg: AppConfig): Database` (Hikari pool, max 5 connections, Flyway `migrate()`, returns Exposed `Database`).
- Produces:
```kotlin
enum class ResumeType { master, brief, full }
data class ProfileRow(val name: String, val titles: List<String>, val location: String, val bioMd: String, val summaryMd: String, val linkedinUrl: String, val githubUrl: String, val email: String, val phone: String)
data class ProjectRow(val slug: String, val name: String, val url: String?, val description: String)
data class ResumeRow(val type: ResumeType, val contentMd: String, val updatedAt: java.time.Instant)
interface ContentRepository { fun profile(): ProfileRow?; fun projects(): List<ProjectRow>; fun currentResume(type: ResumeType): ResumeRow? }
class ExposedContentRepository(db: Database) : ContentRepository
```
- Schema per spec section 5: `profile` (single row enforced by `id smallint primary key check (id = 1)`; adds `linkedin_url`, `github_url`), `projects` (`sort_order`; `url` is nullable because DinkyLink is not public yet), `resumes` (`type`, `content_md`, `is_current boolean`, `created_at timestamptz`).

- [ ] **Step 1: Write failing tests** in `ContentRepositoryTest` (shared container): `profile returns seeded Duke Cvar with three-part location`, `projects are ordered by sort_order with BridgeSpeak.ai first then DinkyLink`, `currentResume returns brief and full but ignores rows with is_current=false`, `currentResume master returns null until inserted` (assert seed leaves master absent only if you do not seed it; seed brief and full only).
- [ ] **Step 2: Run** `./gradlew test --tests '*ContentRepositoryTest*'`. Expected: FAIL.
- [ ] **Step 3: Write V1 and the Exposed tables, repository and `connectAndMigrate`.** V2 seeds: name `Duke Cvar`; location `Fort Collins, Colorado · Denver (hybrid) · Remote`; LinkedIn `https://www.linkedin.com/in/dukecvar/`; GitHub `https://github.com/dukecvar`; placeholder titles, bio, summary, brief and full markdown clearly worded as placeholder text; email the placeholder `hidden@example.invalid` (real address is set later, never in the repo); phone a fake placeholder number. Project seeds: BridgeSpeak.ai (slug `bridgespeak`, url `https://bridgespeak.ai`) and DinkyLink (slug `dinkylink`, url NULL, description says it is not public yet).
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(backend): schema, seed data and content repository`.

### Task 3: Content service and API routes

**Files:**
- Create: `Dtos.kt`, `ContentService.kt`; modify `web/ApiRoutes.kt`, `web/Module.kt`
- Test: `backend/src/test/kotlin/dev/dukecvar/prosite/web/ApiRoutesTest.kt` (uses an in-memory fake `ContentRepository`, no DB)

**Interfaces:**
- Produces (all `@Serializable`):
```kotlin
data class ProjectDto(val slug: String, val name: String, val url: String?, val description: String)
data class LinkDto(val label: String, val url: String)
data class UserInfoDto(val name: String, val titles: List<String>, val location: String, val bioMd: String, val summaryMd: String, val projects: List<ProjectDto>, val links: List<LinkDto>)
data class ResumeDto(val type: String, val contentMd: String, val updatedAt: String)
data class ErrorDto(val error: String, val message: String)
```
- Produces: `class ContentService(repo: ContentRepository)` with `fun userInfo(): UserInfoDto?`, `fun resume(type: ResumeType): ResumeDto?`, `fun invalidate()`. Results are cached in memory until `invalidate()`. `links` is LinkedIn then GitHub only.
- Produces: `class Services(val content: ContentService, val config: AppConfig)`; `fun Application.module(services: Services)` replaces the Task 1 signature (update `HealthTest` and `Main.kt`).

- [ ] **Step 1: Write failing tests**: `userinfo returns 200 with name titles location projects and two links`; `userinfo json never contains the seeded email or phone` (Review Focus 1); `userinfo returns 404 error body when profile row is missing`; `brief returns contentMd with ETag and Cache-Control`; `brief returns 304 when If-None-Match matches`; `full returns 404 {error: "not_found"} when no current full resume` (Review Focus 4); `unknown /api path returns json 404 not html`; `repository exception returns 500 json and no stack trace`.
- [ ] **Step 2: Run** `./gradlew test --tests '*ApiRoutesTest*'`. Expected: FAIL.
- [ ] **Step 3: Implement DTOs, `ContentService`, and the routes.** ETag is a quoted hash of `contentMd` + `updatedAt`; `Cache-Control: public, max-age=300, must-revalidate`. Unmatched `/api/*` routes respond 404 `ErrorDto("not_found", ...)`.
- [ ] **Step 4: Run the full backend test suite.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(backend): userinfo and resume endpoints`.

### Task 4: Static serving, SPA fallback, meta injection, prerender

**Files:**
- Create: `web/SpaRoutes.kt`, `web/MetaInjector.kt`; modify `web/Module.kt`; add dependency `org.commonmark:commonmark`
- Test: `web/MetaInjectorTest.kt`, `web/SpaRoutesTest.kt` (temp dir with a fake `index.html` containing the two markers)

**Interfaces:**
- Consumes: `ContentService` (Task 3), `AppConfig.siteUrl`.
- Produces: `class MetaInjector(indexHtml: String, content: ContentService, siteUrl: String)` with `fun render(path: String): String`. It replaces the marker `<!--app-head-->` with `<title>`, `<meta name="description">`, Open Graph (`og:title`, `og:description`, `og:type`, `og:url`, `og:image` = `$siteUrl/img/profile.jpg`) and a canonical link, and replaces `<!--app-body-->` with commonmark-rendered `summaryMd` + `bioMd` HTML **only for `/` and `/about`**, otherwise an empty string. Titles per route: `About | Duke Cvar`, `Brief Resume | Duke Cvar`, etc.; unknown paths use the base title. All interpolated text goes through an HTML attribute/text escaper; commonmark runs with `escapeHtml(true)`.
- Produces: `fun Route.spaRoutes(staticDir: String, injector: MetaInjector)`: serves existing files from `staticDir` (hashed `/assets/*` get `Cache-Control: public, max-age=31536000, immutable`), and for any other non-`/api` GET returns `injector.render(path)` as `text/html` with status 200.

- [ ] **Step 1: Write failing tests**: `render sets title and og tags for /resume/brief`; `render prerenders about body for /about`; `render escapes quotes and script tags in name and bio` (Review Focus 2: seed name `Duke "<script>x</script>"`, assert no raw `<script>` and attribute intact); `render output never contains email or phone` (Review Focus 1); `GET /about returns shell with meta`; `GET /nope returns the shell with 200`; `GET /api/nope stays json 404` (Review Focus 3); `GET /..%2f..%2fetc%2fpasswd returns shell or 404, never file contents` (Review Focus 3); `GET /assets/app.js returns file with immutable cache header`.
- [ ] **Step 2: Run** `./gradlew test --tests '*MetaInjectorTest*' --tests '*SpaRoutesTest*'`. Expected: FAIL.
- [ ] **Step 3: Implement `MetaInjector` and `spaRoutes`, and mount them after API routes in `module`.** Resolve static paths against the canonical `staticDir` and reject anything that escapes it.
- [ ] **Step 4: Run the full backend suite.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(backend): spa serving with meta injection and about prerender`.

### Task 5: Security headers and OpenAPI

**Files:**
- Create: `web/SecurityHeaders.kt`; modify `web/Module.kt`, `web/ApiRoutes.kt`, `build.gradle.kts`
- Test: `web/SecurityHeadersTest.kt`, `web/OpenApiTest.kt`

**Interfaces:**
- Produces: `fun Application.securityHeaders()` plugin setting `Content-Security-Policy: default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'`, `Strict-Transport-Security: max-age=31536000; includeSubDomains`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin` on all responses, including 404s and errors.
- Produces: the OpenAPI document at `GET /api/openapi.json` via `ktor-openapi`, with every A route documented (request and response schemas from the DTOs, including `ErrorDto` for 404/500).

- [ ] **Step 1: Write failing tests**: `all headers present on /api/health, a spa route, and a 404`; `openapi.json lists the four api paths and the UserInfoDto schema`.
- [ ] **Step 2: Run** the two test classes. Expected: FAIL.
- [ ] **Step 3: Implement the plugin and add route documentation.**
- [ ] **Step 4: Run the full backend suite.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(backend): security headers and openapi spec`.

### Task 6: Frontend scaffold and theme

**Files:**
- Create: `frontend/` Vite React-TS project, `src/theme/tokens.css`, `src/theme/ThemeProvider.tsx`, `public/fonts/` (Inter, JetBrains Mono woff2 with `@font-face`), `index.html` containing `<!--app-head-->` in `<head>` and `<div id="root"><!--app-body--></div>`
- Test: `src/theme/ThemeProvider.test.tsx` (Vitest + RTL, jsdom)

**Interfaces:**
- Produces: `type Theme = 'light' | 'dark'`; `ThemeProvider({children})`; `useTheme(): { theme: Theme; toggle: () => void }`. Initial theme = stored value, else `matchMedia('(prefers-color-scheme: dark)')`. Sets `document.documentElement.dataset.theme`. All storage access is wrapped in try/catch.
- Produces: `tokens.css` defining `--bg --panel --text --accent` etc. for `:root[data-theme=dark]` and `[data-theme=light]` with the Global Constraints values, plus base typography (16.5px, line-height 1.6).
- Produces: npm scripts `dev`, `build`, `test`, `gen:api` (`openapi-typescript http://localhost:8080/api/openapi.json -o src/api/schema.d.ts`), `e2e`. Vite dev server proxies `/api` to `localhost:8080`.

- [ ] **Step 1: Write failing tests**: `defaults to dark when the OS prefers dark and nothing is stored`; `toggle flips theme, sets data-theme, and persists`; `stored value wins over OS preference`; `does not throw when localStorage.getItem and setItem throw` (Review Focus 5).
- [ ] **Step 2: Run** `cd frontend && npm test`. Expected: FAIL.
- [ ] **Step 3: Scaffold the project and implement `ThemeProvider` and `tokens.css`.** Verify that the built `dist/index.html` still contains both markers (`npm run build && grep -c 'app-head\|app-body' dist/index.html` returns 2).
- [ ] **Step 4: Run tests and build.** Expected: PASS and marker check prints `2`.
- [ ] **Step 5: Commit** `feat(frontend): vite scaffold and theme system`.

### Task 7: API client and layout shell

**Files:**
- Create: `src/api/client.ts`, `src/api/schema.d.ts` (generated, committed), `src/layout/navItems.ts`, `NavMenu.tsx`, `SidePanel.tsx`, `Shell.tsx`, `src/App.tsx`, `src/main.tsx`
- Test: `src/layout/NavMenu.test.tsx`, `src/layout/Shell.test.tsx`

**Interfaces:**
- Consumes: `UserInfoDto`, `ResumeDto`, `ErrorDto` types from `schema.d.ts` (run `gen:api` against a running backend).
- Produces: `fetchUserInfo(): Promise<UserInfo>`, `fetchResume(type: 'brief' | 'full'): Promise<Resume>`; both throw `ApiError(status: number, code: string, message: string)` on non-2xx, parsed from the `{error,message}` body.
- Produces: `navItems: NavItem[]` where `NavItem = { label: string; to?: string; href?: string; children?: NavItem[] }`: About; Resume > Brief, Full; Projects > BridgeSpeak.ai, DinkyLink (a project with a non-null `url` links out via `href`; one with a null `url`, i.e. DinkyLink today, links to its internal `/projects/:slug` page); Contact > LinkedIn, GitHub (external), Email ("Verify to view", disabled). Dynamic Resume, Message Me, Login are absent.
- Produces: `Shell` renders `SidePanel` (profile image on banner, name, titles, location, `NavMenu`, an empty `<div data-testid="captcha-slot">`, theme toggle) plus `<Outlet/>`; width 280px on desktop and a hamburger/drawer below 900px.

- [ ] **Step 1: Write failing tests**: `NavMenu shows only top-level items until hovered, then reveals children`; `children also expand on keyboard focus and on tap (aria-expanded toggles)`; `nav contains no Dynamic Resume, Message Me or Login`; `external links open with rel=noopener`; `Shell shows name titles and location from userinfo`; `hamburger opens and closes the drawer on narrow viewports`.
- [ ] **Step 2: Run** `npm test`. Expected: FAIL.
- [ ] **Step 3: Implement the client, nav, panel and shell**, plus the placeholder `public/img/profile.jpg` and `banner.jpg` (any neutral generated images; LinkedIn is login-walled so Duke supplies the real photos later and replaces these files).
- [ ] **Step 4: Run tests.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): api client and left-panel layout`.

### Task 8: Pages

**Files:**
- Create: `src/components/Markdown.tsx`, `src/components/LoadState.tsx`, `src/pages/{About,Resume,Projects,ProjectDetail,Contact,NotFound}.tsx`; modify `src/App.tsx`
- Test: one `*.test.tsx` per page, using a mocked client module

**Interfaces:**
- Produces: `Markdown({source}: {source: string})` using react-markdown with no raw HTML. `LoadState({loading, error, onRetry, children})` shows a spinner, a friendly message with a Retry button on error, or the children.
- Produces routes: `/` redirects to `/about`; `/about`, `/resume/brief`, `/resume/full`, `/projects`, `/projects/:slug`, `/contact`, `*` -> NotFound. `Resume` has a Print/PDF button calling `window.print()`, and `@media print` CSS hides the panel and controls.

- [ ] **Step 1: Write failing tests**: `About renders summary and bio markdown`; `Resume shows the retry state on a 404 and refetches when Retry is clicked` (Review Focus 4); `Resume brief and full call fetchResume with the right type`; `Projects lists both project cards linking to /projects/:slug`; `ProjectDetail shows the description and external link when url is set, shows a "not public yet" note and no link when url is null, and NotFound for an unknown slug`; `Contact shows LinkedIn and GitHub links and the Verify to view placeholder with no email or phone in the DOM`; `unknown route renders NotFound`.
- [ ] **Step 2: Run** `npm test`. Expected: FAIL.
- [ ] **Step 3: Implement components and pages.**
- [ ] **Step 4: Run tests.** Expected: PASS. Also run `npx tsc --noEmit` and expect no errors.
- [ ] **Step 5: Commit** `feat(frontend): about, resume, projects and contact pages`.

### Task 9: End-to-end smoke test

**Files:**
- Create: `frontend/playwright.config.ts`, `frontend/e2e/smoke.spec.ts`

**Interfaces:**
- Consumes: the running stack from Task 10 (`BASE_URL` env, default `http://localhost:8080`).

- [ ] **Step 1: Write the test** `smoke.spec.ts`: `about loads by default with name in panel`; `hover over Resume reveals Brief and Full, and clicking Brief shows the brief resume`; `theme toggle switches data-theme and survives reload`; `link-preview tags present in the raw HTML of /resume/brief` (via `request.get`, not the browser); `unknown route shows the not-found page`.
- [ ] **Step 2: Run** `npm run e2e` with the stack down. Expected: FAIL (connection refused).
- [ ] **Step 3: Start the stack** (`docker compose -f deploy/docker-compose.yml up -d --build` after Task 10), then run `npm run e2e`. Expected: PASS.
- [ ] **Step 4: Commit** `test(e2e): playwright smoke test`.

### Task 10: Docker image and Compose stack

**Files:**
- Create: `Dockerfile`, `deploy/docker-compose.yml`, `deploy/Caddyfile`, `deploy/.env.example`, `.dockerignore`

**Interfaces:**
- Consumes: `AppConfig` env names from Task 1.
- Produces: services `proxy` (Caddy, ports 80/443), `app` (image built from the Dockerfile, `JAVA_TOOL_OPTIONS=-Xmx256m`, healthcheck on `/api/health`, `depends_on` db healthy), `db` (`postgres:16-alpine`, named volume, `pg_isready` healthcheck, no ports). Caddy site address comes from `SITE_ADDRESS` (default `:80`, so a tunnel can front it; set to `dukecvar.dev` for automatic HTTPS) and reverse-proxies to `app:8080`.

- [ ] **Step 1: Write the multi-stage Dockerfile**: node stage runs `npm ci && npm run build`; gradle stage builds the fat JAR (`shadowJar` or Ktor plugin `buildFatJar`); final stage `eclipse-temurin:21-jre-alpine` copies the JAR and `frontend/dist` to `/app/static`, runs as a non-root user.
- [ ] **Step 2: Write compose, Caddyfile and `.env.example`** (documenting `POSTGRES_PASSWORD`, `DB_*`, `SITE_URL`, `SITE_ADDRESS`).
- [ ] **Step 3: Verify**: `cp deploy/.env.example deploy/.env && docker compose -f deploy/docker-compose.yml up -d --build`, then `curl -s localhost/api/health` returns `{"status":"ok"}`, `curl -s localhost/about | grep -c '<title>About'` returns `1`, `docker compose ps` shows all healthy, `docker stats --no-stream` shows the `app` container under 400 MB, and `nmap`/`docker compose port db 5432` shows no published Postgres port.
- [ ] **Step 4: Run** the Task 9 smoke test against it. Expected: PASS.
- [ ] **Step 5: Commit** `feat(deploy): dockerfile and compose stack`.

### Task 11: CI

**Files:**
- Create: `.github/workflows/ci.yml`

- [ ] **Step 1: Write the workflow** with jobs `backend` (JDK 21, `./gradlew test`, Docker available for Testcontainers), `frontend` (Node LTS, `npm ci`, `npm test`, `npx tsc --noEmit`, `npm run build`), and `image` (needs both; builds the Dockerfile; on `main` pushes `ghcr.io/dukecvar/prosite:latest` and `:<sha>` using `GITHUB_TOKEN`, `packages: write`).
- [ ] **Step 2: Validate** locally with `actionlint .github/workflows/ci.yml` (skip if not installed and say so). Expected: no errors.
- [ ] **Step 3: Commit, push the branch, and confirm** the Actions run goes green on GitHub. Expected: all three jobs pass.

### Task 12: README and system diagram

**Files:**
- Create: `docs/system-diagram.md` (Mermaid); modify `README.md`

- [ ] **Step 1: Write the diagram** showing browser, (optional tunnel), Caddy, Ktor app (API, static, meta injection), Postgres, and the future Claude API box labeled "sub-project C".
- [ ] **Step 2: Write the README**: project summary, the A/B/C roadmap, dependencies, how to run locally (backend with Testcontainers or local Postgres, `npm run dev`), how to build, how to deploy (`docker compose pull && up -d`, the ingress options), env var table, and how to replace seed content and images.
- [ ] **Step 3: Verify** that every command in the README works from a clean checkout (run the quick-start commands). Expected: they succeed.
- [ ] **Step 4: Commit** `docs: readme and system diagram`.
