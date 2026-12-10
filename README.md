# prosite

The professional website for dukecvar.dev, aimed at recruiters and employers: an About page, brief and full resumes, projects, and contact details.

## Roadmap

- **A. Foundation and public site (done).** Ktor backend, React frontend, Postgres, Docker/Compose deploy stack and CI. Public read-only pages and API.
- **B. Admin, messages, captcha (done).** GitHub-only admin login, an in-browser content editor, a Message Me form with an admin inbox, and Cloudflare Turnstile gating of the email, the phone and Message Me. See [Admin, captcha and messages](#admin-captcha-and-messages).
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

## Features

- Public pages: About, brief and full resumes, projects. Email and phone are hidden until a visitor passes a Cloudflare Turnstile check.
- Message Me: a verified visitor can send a message (name, email, subject, body), stored in the database. Rate limited to 5 per hour per client IP.
- Admin: the single GitHub account whose id is `ADMIN_GITHUB_ID` can log in with GitHub and edit the profile, contact details, projects and resumes in the browser, and read the message inbox. There are no passwords.
- Contact details are written in resume and bio text as the placeholders `{{email}}` and `{{phone}}`; the server fills them in only for verified viewers.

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
| `SITE_URL` | `https://dukecvar.dev` | Base URL used for canonical links and meta tags. Also the exact Origin that state-changing requests must send, and `https://` turns on the `Secure` cookie flag |
| `ADMIN_GITHUB_ID` | unset | Numeric GitHub user id allowed to log in. Must be a number, otherwise startup fails |
| `GITHUB_CLIENT_ID` | unset | GitHub OAuth app client id |
| `GITHUB_CLIENT_SECRET` | unset | GitHub OAuth app client secret |
| `TURNSTILE_SITE_KEY` | unset | Cloudflare Turnstile site key (public; the page receives it) |
| `TURNSTILE_SECRET_KEY` | unset | Cloudflare Turnstile secret key |
| `COOKIE_SECRET` | unset | Signs the captcha pass cookie; required to enable login too. Shorter than 32 bytes counts as unset |
| `CLIENT_IP_HEADER` | `X-Forwarded-For` | Header carrying the client IP for rate limiting; the last entry is used. Blank means the default |
| `GITHUB_WEB_BASE` | `https://github.com` | Override for tests only (the e2e stub) |
| `GITHUB_API_BASE` | `https://api.github.com` | Override for tests only |
| `TURNSTILE_VERIFY_URL` | `https://challenges.cloudflare.com/turnstile/v0/siteverify` | Override for tests only |

Blank values count as unset. Login needs `ADMIN_GITHUB_ID`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` and `COOKIE_SECRET`; the captcha needs `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY` and `COOKIE_SECRET`. Each feature is off unless all of its variables are set, and the site still runs without them. For local development, set the callback URL of the GitHub OAuth app to `http://localhost:8080/api/auth/github/callback` and use `SITE_URL=http://localhost:8080` (served by the backend, not the Vite dev server, so the Origin matches).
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

Settings used above: `ADMIN_GITHUB_ID`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY` and `COOKIE_SECRET` enable the features; `GITHUB_WEB_BASE`, `GITHUB_API_BASE` and `TURNSTILE_VERIFY_URL` send GitHub and Turnstile calls to the stub; `E2E_ADMIN=1` unskips the admin tests. The Turnstile keys shown are Cloudflare's published always-pass test keys.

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
| `ADMIN_GITHUB_ID`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | blank (login off) | GitHub login; see below |
| `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY` | blank (captcha off) | Turnstile captcha; see below |
| `COOKIE_SECRET` | blank | Captcha cookie signing, at least 32 characters; required to enable both login and captcha |
| `CLIENT_IP_HEADER` | blank (`X-Forwarded-For`) | Client IP header for the message rate limit |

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

## Admin, captcha and messages

### Set up

1. **GitHub OAuth app.** GitHub > Settings > Developer settings > OAuth Apps > New. Set the authorization callback URL to `<SITE_URL>/api/auth/github/callback` (for example `https://dukecvar.dev/api/auth/github/callback`). Copy the client id into `GITHUB_CLIENT_ID` and generate a client secret for `GITHUB_CLIENT_SECRET`.
2. **Admin id.** Put your numeric GitHub user id in `ADMIN_GITHUB_ID` (the `id` field of `https://api.github.com/users/<your-login>`). Only that account can log in; any other GitHub account gets a 403 "Not authorized" page.
3. **Turnstile widget.** Cloudflare dashboard > Turnstile > Add widget, for your domain. Put the site key in `TURNSTILE_SITE_KEY` and the secret key in `TURNSTILE_SECRET_KEY`.
4. **Cookie secret.** Generate one with `openssl rand -hex 32` and set `COOKIE_SECRET`. The code signs the captcha pass cookie with it (admin sessions are random tokens stored hashed in the database), but it is also required to enable login. A missing value, or one shorter than 32 bytes, disables both login and captcha. Changing it invalidates existing captcha passes.
5. Set the variables in `deploy/.env` and restart the stack. Then open `<SITE_URL>/api/auth/github/start` (the site's login link goes there) to log in.

### Client IP and the rate limit

Messages are limited to 5 per hour per client IP. The counters live in memory, so they reset when the app restarts. The IP is read from the header named by `CLIENT_IP_HEADER` (default `X-Forwarded-For`), taking the last entry, and falls back to the socket address when the header is absent.

- **Caddy as the only ingress** (port-forward, or Caddy's automatic HTTPS): the default is right, because Caddy 2.10 without `trusted_proxies` treats an incoming `X-Forwarded-For` as untrusted and replaces it with the real peer address (it does not append), so the last entry is trustworthy when Caddy is the sole ingress.
- **Cloudflare Tunnel in front of Caddy:** set `CLIENT_IP_HEADER=CF-Connecting-IP`. Otherwise the last `X-Forwarded-For` entry is the tunnel, not the visitor.
- **Spoofing:** only trust a header your own ingress sets or overwrites. If the app port can be reached by anything that does not go through that ingress, a client can send any value and dodge the limit. Compose publishes only Caddy's ports, so keep it that way.

### Behaviour

- **Origin check.** Every request other than GET, HEAD and OPTIONS must send an `Origin` header exactly equal to the site origin derived from `SITE_URL`; anything else gets 403. Set `SITE_URL` to the URL people really use.
- **Login.** The login start and callback endpoints answer 404 `login_disabled` when login is not configured. Admin sessions expire after 12 hours idle or 7 days in total, whichever comes first.
- **Captcha.** A visitor solves the Turnstile widget, the server verifies it, and sets a signed `captcha_pass` cookie valid for 24 hours. Email, phone and Message Me need that cookie (or an admin session). Responses that can contain contact details are sent `Cache-Control: private, no-store`, so they are not cached by shared caches.
- **Leak guard.** Saving public text (bio, summary, resumes, project descriptions) is rejected if it contains the literal email, or the phone number (matched by its last 9 digits, ignoring punctuation). Use `{{email}}` and `{{phone}}` instead.
- **Limitation.** The captcha stops bulk scraping. A person who passes it can still copy the details.

### Content rule

Enter real content (name, titles, location, email, phone, projects, resumes) through the admin editor. Never put your real email or phone in the repository, in a migration, or in `deploy/.env.example`.

## Replacing content

- Text content (profile, resumes, projects) is seeded by the Flyway migration `backend/src/main/resources/db/migration/V2__seed.sql`. It is placeholder text, including the placeholder email (`hidden@example.invalid`); DinkyLink has no public URL yet. Replace it through the admin editor (see above), not by editing the migration.
- Do not edit `V2__seed.sql` once a database has applied it: Flyway checksum validation fails, the app refuses to boot, the healthcheck never passes and the proxy never starts. Editing `V2` is fine only before the first deploy of a given database; the normal route is the admin editor.
- Edits made in the admin editor take effect immediately. After a manual database edit (psql), restart the app, because the in-memory content cache is cleared only by a restart.
- Profile and banner images are in `frontend/public/img/`. The current ones are placeholders; replace them with the LinkedIn photos.
- The server reads `index.html` once at startup, so restart the app after rebuilding the frontend outside Docker.

## Security notes

- Email and phone are returned only to verified viewers (a valid captcha pass or an admin session) and those responses are `private, no-store`. The captcha deters bulk scraping, not a determined person.
- Admin access is a GitHub login restricted to one numeric user id; sessions are server-side (random token, only its hash is stored).
- State-changing requests must carry the exact site Origin.
- Secrets (`GITHUB_CLIENT_SECRET`, `TURNSTILE_SECRET_KEY`, `COOKIE_SECRET`) live only in `deploy/.env` and are redacted when the config is logged.
- The app sets its own security headers (CSP, HSTS and others); Caddy does not add duplicates.
- Postgres has no published port; only Caddy publishes ports.
- `deploy/.env` holds the database password and the secrets above, and is excluded from version control.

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
