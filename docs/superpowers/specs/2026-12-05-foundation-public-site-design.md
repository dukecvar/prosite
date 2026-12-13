# Sub-project A: Foundation and Public Site, Design

Date: 2026-12-05
Status: Draft, pending review
Parent brief: `../../../initial.md`

## 1. Context and decomposition

`dukecvar.dev` is a professional site aimed at recruiters and employers. The full brief is split into three sub-projects, each with its own spec, plan and build:

- **A: Foundation and public site (this spec).** Infrastructure, theme, navigation, About, Brief and Full resume, Projects, Contact links, and the read-only API.
- **B: Admin, messages and captcha.** Login, field editing, the messages inbox, Message Me, and captcha gating of email and phone.
- **C: AI resume engine.** AI model configuration, brief and full generation, the Dynamic Resume page, caching, PDF export, the visitor counter, and bot detection.

### Success criteria for A
- A recruiter can open the site, read About and the resumes, and find the project and contact links on desktop or mobile.
- Pasting the URL into LinkedIn or Slack shows a proper title, description and image. The About page is crawlable.
- The whole stack runs with `docker compose up` on a 2015 MBP running Linux, and moves unchanged to a small cloud VPS.
- Idle memory is small enough for a 512 MB box.

### Out of scope for A
Auth, captcha, any writes, AI, PDF generation, the visitor counter, Message Me, Dynamic Resume, and Login/Edit. The nav items for these are hidden in A, so the live site never shows dead links.

## 2. Decisions

| Topic | Decision |
|---|---|
| Frontend | Vite + React + TypeScript, React Router, plain CSS with custom properties |
| Backend | Kotlin + Ktor (Gradle Kotlin DSL) |
| Database | Postgres, Flyway migrations run at startup |
| SEO | SPA plus server-side meta tag injection and a prerendered About body (option "a") |
| Hosting | Docker Compose, and ingress left open (Cloudflare Tunnel, port-forward or other) |
| Theme | Light and dark, toggle, defaults to the OS setting |
| Source | `github/dukecvar/prosite`, monorepo |

## 3. Architecture

### Runtime (Docker Compose, three containers)
- **proxy:** Caddy. It terminates HTTPS, or forwards plain HTTP if a tunnel sits in front. It's the only container with published ports.
- **app:** one Ktor service that does three jobs: a JSON API under `/api/*`, serving the built React bundle, and returning `index.html` for SPA routes with per-page `<title>`, description and Open Graph tags injected plus a small prerendered About body for crawlers.
- **db:** Postgres, with a named volume and no published port.

### Repo layout
```
/backend      Kotlin + Ktor, Gradle (Kotlin DSL)
/frontend     Vite + React + TS
/deploy       docker-compose.yml, Caddyfile, .env.example
/docs         system diagram, specs
README.md
```

### Build
A multi-stage Dockerfile. Stage 1 builds the frontend. Stage 2 builds the Ktor fat JAR and copies the frontend `dist/` into it. The final stage is a slim JRE image running the JAR with `-Xmx256m`. One image and one `docker compose up`.

### Backend internals
- Data access with Exposed or jOOQ (chosen in the plan). Flyway handles migrations.
- Config comes from environment variables. No secrets are in the repo, and `.env.example` documents them.
- The backend publishes an OpenAPI spec generated from the Ktor routes. The frontend generates its TypeScript types from it, so contract drift fails the frontend build.

## 4. Frontend

### Layout
- **Desktop:** a fixed left panel (~280px) and a scrolling main area.
- **Mobile:** the panel collapses into a top bar with a hamburger that opens a drawer.
- **Panel contents, top to bottom:** profile photo over a background banner, name, titles, location, menu, then the captcha slot at the bottom center (an empty placeholder in A, filled in by B).
- **Menu:** top-level items show by default. Children expand on hover on desktop and on tap on mobile, and the expanded state is keyboard accessible.
- **Images:** you place the LinkedIn profile and background images in `frontend/public/img/`. A placeholder is used if they're missing.

### Theme
All styling uses CSS custom properties on `:root`, with a `data-theme="light|dark"` override. The toggle persists to localStorage, and the default follows `prefers-color-scheme`.

| | Dark | Light |
|---|---|---|
| Background | `#0f1419` | `#f7f8fa` |
| Panel | `#151b23` | `#ffffff` |
| Text | `#e6e9ee` | `#1a202c` |
| Accent (teal) | `#2dd4bf` | `#0f766e` |

Fonts are Inter for UI and body text and JetBrains Mono for small accents, both self-hosted (no third-party font requests). Contrast is at least WCAG AA in both themes. Body text is 16–17px at a 1.6 line height.

### Pages
- **About (default):** the professional summary and bio, rendered from markdown.
- **Brief and Full Resume:** markdown rendered from the API, with a Print/PDF button using a print stylesheet. Server-side PDF arrives with C.
- **Projects:** a list page with a card each for BridgeSpeak.ai and DinkyLink. The menu children link out to the projects' sites.
- **Contact:** LinkedIn and GitHub links render. Email and phone show a "Verify to view" placeholder that B wires to the captcha. No sensitive value is in the HTML or API response in A.

### Routing and SEO
React Router paths: `/about`, `/resume/brief`, `/resume/full`, `/projects`, `/projects/:slug`, `/contact`. The server injects meta tags per route and a prerendered About body.

## 5. Data model (Flyway)

- `profile`: a single row with `name`, `titles` (array), `location`, `bio_md`, `summary_md`, `linkedin_url`, `github_url`, `email`, `phone`. Email and phone are never returned by A's API.
- `projects`: `id`, `slug`, `name`, `url`, `description`, `sort_order`.
- `resumes`: `id`, `type` (`master`, `brief` or `full`), `content_md`, `is_current`, `created_at`. This shape lets C add dynamic types and the "mark old" behavior without a redesign.
- A seed migration loads placeholder content. Until C exists, brief and full markdown are hand-authored in the DB, and B's editor will later edit the same tables.

## 6. API (read-only, prefixed `/api`)

- `GET /api/userinfo`: name, titles, location, bio and summary, the project list, and public contact links. Email and phone are excluded.
- `GET /api/resumes/current/brief` and `GET /api/resumes/current/full`: `{ type, contentMd, updatedAt }`, with `ETag` and `Cache-Control`.
- `GET /api/health`: for Docker healthchecks.
- Errors return `{ error, message }`, and the frontend shows a friendly retry state.
- Security headers (CSP, HSTS, `X-Content-Type-Options`) are set in Ktor and Caddy. Meta injection data is cached in memory.

## 7. Testing and delivery

- **Backend:** Ktor `testApplication` for routes, Testcontainers Postgres for the DB layer, and dedicated tests for meta injection.
- **Frontend:** Vitest and React Testing Library for components, plus one Playwright smoke test covering nav and theme.
- **CI (GitHub Actions):** build, test, build the image, and publish to GHCR on `main`. Deploy is `docker compose pull && up -d`.
- **Docs:** `README.md` (summary, dependencies, build, deploy, run) and a system diagram in `/docs`.

## 8. Assumptions to confirm
- You supply the LinkedIn images and the real About, bio and resume text. Seed placeholders cover the gap.
- The captcha slot, the hidden nav items, and the "Verify to view" placeholder are only stubs in A.
