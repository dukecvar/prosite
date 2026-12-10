# prosite

The professional website for dukecvar.dev, aimed at recruiters and employers: an About page, brief and full resumes, projects, and contact details.

## Roadmap

- **A. Foundation and public site (done).** Ktor backend, React frontend, Postgres, Docker/Compose deploy stack and CI. Public read-only pages and API.
- **B. Admin, messages, captcha (future).** A password-protected admin editor for content, and a captcha-protected contact form that stores messages.
- **C. AI resume engine and visitor counter (future).** Tailors resumes using the Claude API and adds a visitor counter.

## Stack

| Layer | Technology |
|---|---|
| Backend | Kotlin, Ktor (Netty), Exposed, Flyway, HikariCP, JDK 25 |
| Frontend | React 18, TypeScript, Vite, react-router, vitest, Playwright |
| Database | Postgres 16 |
| Proxy | Caddy 2 (optional automatic HTTPS) |
| Packaging | Single Docker image (multi-stage), Docker Compose |
| CI | GitHub Actions: backend tests, frontend tests and build, image to GHCR |

## Prerequisites

- JDK 25 (Gradle auto-provisions it through the foojay toolchain resolver if you do not have one)
- Node 22
- Docker with Compose v2 (also required by the backend tests, via Testcontainers)
- Postgres 16, run through Docker (see below); no local install needed

## Run locally for development

1. Start a throwaway Postgres:

   ```sh
   docker run --rm --name prosite-pg -e POSTGRES_DB=prosite -e POSTGRES_USER=prosite \
     -e POSTGRES_PASSWORD=dev -p 5432:5432 postgres:16-alpine
   ```

2. Run the backend (Flyway creates the schema and seed data on startup):

   ```sh
   cd backend
   DB_URL=jdbc:postgresql://localhost:5432/prosite DB_USER=prosite DB_PASSWORD=dev ./gradlew run
   ```

3. In another terminal, run the frontend dev server (proxies `/api` to `localhost:8080`):

   ```sh
   cd frontend
   npm ci
   npm run dev
   ```

Backend environment variables (from `AppConfig.kt`):

| Variable | Default | Notes |
|---|---|---|
| `DB_URL` | none | Required. JDBC URL, e.g. `jdbc:postgresql://localhost:5432/prosite`. A missing or blank value stops startup with `DB_URL is required` |
| `DB_USER` | empty | Database user. Empty is accepted by the code, but a real Postgres needs one |
| `DB_PASSWORD` | empty | Database password. Same note as `DB_USER` |
| `PORT` | `8080` | HTTP port. A non-numeric value stops startup with a clear message |
| `STATIC_DIR` | `/app/static` | Directory of the built frontend; `index.html` is read once at startup. Not needed with the Vite dev server |
| `SITE_URL` | `https://dukecvar.dev` | Base URL used for canonical links and meta tags |

## Test

```sh
# Backend (Testcontainers starts Postgres, so Docker must be running)
cd backend && ./gradlew test

# Frontend
cd frontend && npm test && npx tsc --noEmit

# End-to-end smoke test against a running stack (default BASE_URL http://localhost:8080)
cd frontend && npx playwright install chromium   # once
BASE_URL=http://localhost:8080 npm run e2e
```

The e2e target must serve the built frontend: either the Compose stack, or the dev setup above with `npm run build` run first and the backend started with `STATIC_DIR=<absolute path to frontend/dist>` (and `SITE_URL=http://localhost:8080`). The Vite dev server is not a valid target because the tests check server-injected meta tags in the raw HTML.

The admin, captcha and Message Me flows (`e2e/admin.spec.ts`) are skipped unless `E2E_ADMIN=1` is set. They need the dev setup above with a fresh database (the inbox must start empty), internet access (the real Turnstile widget script loads from challenges.cloudflare.com; Cloudflare's always-pass test keys are used), and the backend pointed at the local GitHub/Turnstile stub that Playwright starts on `127.0.0.1:9099` (`e2e/stub-server.mjs`):

```sh
cd frontend && npm run build && cd ..
DB_URL=jdbc:postgresql://localhost:5432/prosite DB_USER=prosite DB_PASSWORD=dev \
STATIC_DIR=$PWD/frontend/dist SITE_URL=http://localhost:8080 \
ADMIN_GITHUB_ID=4242 GITHUB_CLIENT_ID=x GITHUB_CLIENT_SECRET=y \
TURNSTILE_SITE_KEY=1x00000000000000000000AA TURNSTILE_SECRET_KEY=1x0000000000000000000000000000000AA \
COOKIE_SECRET=$(openssl rand -hex 32) \
GITHUB_WEB_BASE=http://localhost:9099 GITHUB_API_BASE=http://localhost:9099 \
TURNSTILE_VERIFY_URL=http://localhost:9099/turnstile/siteverify \
backend/gradlew -p backend run

cd frontend && E2E_ADMIN=1 BASE_URL=http://localhost:8080 npx playwright test
```

The admin test edits the location and restores it afterwards. The e2e tests are not part of CI.

Colima users on macOS need these variables for the backend tests:

```sh
export DOCKER_HOST=unix://$HOME/.colima/default/docker.sock
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
export TESTCONTAINERS_RYUK_DISABLED=true
```

## API contract and generated types

The served OpenAPI document is snapshotted in `frontend/src/api/openapi.json`, and `frontend/src/api/schema.d.ts` is generated from that snapshot (no running backend needed). Both files are committed. Drift is caught from both sides:

- A backend test (`OpenApiTest`) compares `/api/openapi.json` with the snapshot and fails if they differ.
- The CI frontend job runs `npm run gen:api` and fails if `schema.d.ts` changes.

When you change the API:

```sh
cd backend && UPDATE_OPENAPI_SNAPSHOT=1 ./gradlew test --tests '*OpenApiTest' --rerun-tasks
cd ../frontend && npm run gen:api
```

Then commit both files.

## Build and run the full stack

```sh
cp deploy/.env.example deploy/.env      # then edit POSTGRES_PASSWORD
docker compose -f deploy/docker-compose.yml up -d --build
```

The stack is Postgres, the app and Caddy. Settings in `deploy/.env`:

| Variable | Default | Purpose |
|---|---|---|
| `POSTGRES_PASSWORD` | none, required | Database password; also used by the app |
| `APP_TAG` | `latest` | Tag of `ghcr.io/dukecvar/prosite` the app service uses |
| `SITE_URL` | `https://dukecvar.dev` | Canonical base URL for meta tags |
| `SITE_ADDRESS` | `:80` | Caddy site address. `:80` is plain HTTP (behind a tunnel or port-forward); `dukecvar.dev` enables automatic HTTPS |
| `HTTP_PORT` / `HTTPS_PORT` | `80` / `443` | Host ports published by Caddy; remap them on a dev machine, e.g. `HTTP_PORT=8081` |

The first cold image build is slow (about 15 minutes, mostly the Gradle dependency layer); later builds are cached.

## Deploy

CI builds and pushes `ghcr.io/dukecvar/prosite` (tags `latest` and the commit sha) on pushes to `main`. On the host:

```sh
docker compose -f deploy/docker-compose.yml pull
docker compose -f deploy/docker-compose.yml up -d
```

Pin a release by setting `APP_TAG` to a commit sha in `deploy/.env`. The first publish to GHCR creates a private package: make it public in the GitHub package settings, or run `docker login ghcr.io` on the host before pulling.

Ingress is deliberately left open. Options:

- Cloudflare Tunnel pointed at Caddy, with `SITE_ADDRESS=:80`.
- Router port-forward plus dynamic DNS, with `SITE_ADDRESS=:80` or `dukecvar.dev`.
- Caddy automatic HTTPS directly: `SITE_ADDRESS=dukecvar.dev` with ports 80 and 443 reachable from the internet.

Status: the compose file has not yet been exercised end to end with Compose v2, and CI has not yet run on GitHub. Verify on first deploy.

## Replacing content

- Text content (profile, resumes, projects) is seeded by the Flyway migration `backend/src/main/resources/db/migration/V2__seed.sql`. It is placeholder text, including the placeholder email (`hidden@example.invalid`); DinkyLink has no public URL yet. The admin editor arrives in sub-project B.
- Do not edit `V2__seed.sql` once a database has applied it: Flyway checksum validation fails, the app refuses to boot, the healthcheck never passes and the proxy never starts. Put real content in a new migration instead, e.g. `V3__real_content.sql` using `UPDATE` statements. Editing `V2` is fine only before the first deploy of a given database.
- After any manual database edit (psql), restart the app. The in-memory content cache is cleared only by a restart until the editor in sub-project B lands.
- Profile and banner images are in `frontend/public/img/`. The current ones are placeholders; replace them with the LinkedIn photos.
- The server reads `index.html` once at startup, so restart the app after rebuilding the frontend outside Docker.

## Security notes

- Email and phone are stored in the database but are never returned by any sub-project A endpoint.
- The app sets its own security headers (CSP, HSTS and others); Caddy does not add duplicates.
- Postgres has no published port; only Caddy publishes ports.
- `deploy/.env` holds the database password and is excluded from version control.

## Repository layout

```
backend/    Ktor app (Gradle), Flyway migrations in src/main/resources/db/migration
frontend/   React + Vite app, e2e/ Playwright test, public/ static assets
deploy/     docker-compose.yml, Caddyfile, .env.example
docs/       system-diagram.md, superpowers/specs and superpowers/plans
Dockerfile  multi-stage image build (frontend, backend, runtime)
.github/    CI workflow
```

## Documentation

- [System diagram](docs/system-diagram.md)
- [Design spec](docs/superpowers/specs/2026-12-05-foundation-public-site-design.md)
- [Implementation plan](docs/superpowers/plans/2026-12-05-foundation-public-site.md)
