# Sub-project B: Admin, Messages and Captcha, Design

Date: 2026-12-10
Status: Draft, pending review
Parent brief: `../../../initial.md`
Builds on: `2026-12-05-foundation-public-site-design.md` (sub-project A, merged)

## 1. Context

A shipped the read-only public site. B adds the owner's admin area, the Message Me flow and the captcha that gates contact details. C (AI resume engine, visitor counter, bot detection) follows.

### Goal
The owner can maintain the site from the browser, and visitors can reach the owner without email and phone being scraped.

### In scope
- Login and logout through GitHub, restricted to one account.
- Editing name, titles, location, contact details, projects, and the master, brief and full resumes.
- Message Me form, and an inbox to list, read, mark and delete messages.
- Cloudflare Turnstile captcha gating email, phone and Message Me.
- `{{email}}` and `{{phone}}` placeholders in resumes, bio and summary.

### Out of scope (belongs to C)
AI model settings, AI regeneration of brief and full resumes, Dynamic Resume, generated-resume list and delete endpoints, the visitor counter, bot detection. Until C exists the owner edits brief and full by hand. The "AI model" nav link stays hidden.

## 2. Decisions

| Topic | Decision |
|---|---|
| Captcha | Cloudflare Turnstile. The server verifies each token with Cloudflare. |
| Admin auth | GitHub OAuth only, allowing one numeric GitHub user id. No passwords. |
| Sessions | Admin: database session. Captcha pass: signed, stateless cookie. |
| Contact details in text | Placeholders `{{email}}` and `{{phone}}`, filled in server-side. |
| Notifications | None. Messages are stored and shown in the inbox. |
| Defaults | Captcha pass 24 h. Admin session 12 h idle and 7 days absolute. Messages: 5 per hour per client address, subject at most 200 characters, body at most 5,000. |

## 3. Authentication and sessions

### Login flow
1. `GET /api/auth/github/start` sets a short-lived cookie holding a random `state` and a PKCE verifier, then redirects to GitHub.
2. `GET /api/auth/github/callback` checks `state`, exchanges the code (with the PKCE verifier), reads the GitHub user id, then discards the GitHub token.
3. If the id equals `ADMIN_GITHUB_ID`, the server creates a session and sets the session cookie, then redirects to the site. Otherwise it shows "Not authorized" and creates no session.
4. `GET /api/auth/me` returns `{ loggedIn, login? }`. `POST /api/auth/logout` deletes the session row and clears the cookie.

### Session
- The cookie holds a random token. The database stores only its SHA-256 hash.
- Cookie flags: `HttpOnly`, `SameSite=Lax`, `Path=/`, and `Secure` when `SITE_URL` is https.
- A session expires after 12 hours without use or 7 days after creation. Each request refreshes `last_seen_at`. Expired rows are purged opportunistically.

### Request protection
- Every admin endpoint checks the session on the server.
- Every state-changing request (non-GET) must carry an `Origin` header equal to the origin of `SITE_URL`. Others get 403.
- There is no development bypass. Tests inject fake GitHub and Turnstile clients. Local development uses a second OAuth app with a `localhost` callback and Cloudflare's published test keys.

## 4. Captcha

- The captcha slot at the bottom of the left panel renders the Turnstile widget.
- `POST /api/captcha/verify { token }`: the server calls Cloudflare's siteverify endpoint. On success it sets `captcha_pass`, a cookie holding an expiry timestamp and an HMAC-SHA256 signature keyed with `COOKIE_SECRET`. It lasts 24 hours.
- Email and phone are included in responses, and `POST /api/messages` is allowed, only when the pass cookie is valid or an admin session exists.
- Responses whose content depends on the cookie (`/api/userinfo` and `/api/resumes/current/*`) send `Cache-Control: private, no-store` and `Vary: Cookie`. The prerendered HTML and meta tags never contain contact values.
- CSP gains `challenges.cloudflare.com` for `script-src`, `frame-src` and `connect-src`. Nothing else is loosened.
- The Turnstile site key reaches the browser through `/api/userinfo` (`captchaSiteKey`). If either Turnstile key is unset, the widget is not shown and contact details stay hidden.
- Limitation: the captcha stops bulk scraping. A person who passes it can still copy the details.

## 5. Data model

A new migration `V3__admin.sql` adds:
- `admin_sessions(token_hash text primary key, created_at, last_seen_at, expires_at)`.
- `messages(id, from_name, from_email, subject, body, read boolean default false, created_at)`.

Existing `profile`, `projects` and `resumes` tables are kept. Saving a resume inserts a new row with `is_current = true` and clears the flag on the previous current row of that type, so history stays in the database. The seeded placeholder content is replaced by the owner through the editor; no content migration is needed.

## 6. API

All under `/api`. Errors keep the `{ error, message }` shape. Added statuses: 401 (no session), 403 (wrong origin, or captcha not passed), 422 (validation, with per-field messages), 429 (rate limit).

| Who | Endpoint | Behavior |
|---|---|---|
| Anyone | `GET /userinfo` | As in A, plus `captchaSiteKey`; email and phone only if verified or admin. |
| Anyone | `GET /resumes/current/{brief,full}` | As in A, with placeholders substituted. |
| Anyone | `POST /captcha/verify` | Described above. |
| Verified | `POST /messages` | Stores a message. Validates email format and lengths. Rate limited. |
| Anyone | `/auth/github/start`, `/auth/github/callback`, `GET /auth/me`, `POST /auth/logout` | Section 3. |
| Admin | `GET /admin/content` | Raw editable values with placeholders intact: profile fields (including email and phone), projects, and the master, brief and full markdown. |
| Admin | `POST /userinfo` | Partial update. Accepts any of `name`, `titles`, `location`, `bioMd`, `summaryMd`, `linkedinUrl`, `githubUrl`, `email`, `phone`, `projects` (replaces the whole list), `masterResumeMd`, `briefResumeMd`, `fullResumeMd`. Invalidates the content cache. |
| Admin | `GET /messages`, `GET /messages/{id}`, `POST /messages/{id}` (`{ read }`), `DELETE /messages/{id}` | Inbox. |

### Rules
- Placeholders `{{email}}` and `{{phone}}` are substituted in resumes, bio and summary. Unverified visitors get "Verify to view" text in their place.
- A save is rejected (422) if any public text contains the literal email or phone, using the values after the same save. Phone numbers are compared by their digits only.
- Project URLs must be `http` or `https`. Project slugs are unique.
- Message text is rendered as plain text, never as markdown or HTML.
- The message rate limit is held in memory and resets on restart. The client address comes from a configurable header (`CLIENT_IP_HEADER`, default `X-Forwarded-For`, last hop trusted); behind a Cloudflare Tunnel set it to `CF-Connecting-IP`.
- The committed OpenAPI snapshot and `schema.d.ts` are regenerated.

## 7. Frontend

- **Left panel:** visitors see "Login" and the captcha slot. When logged in: "Logout", an `(edit)` link beside name, titles, location, contact and projects, and "Messages" with an unread count.
- **Editing:** each `(edit)` opens a form in the main area with its own Save and inline field errors. Resume editors are a markdown textarea with live preview and a placeholder reminder.
- **Message Me:** under Contact, always visible, disabled with "Verify to send" until the captcha passes. Email format is checked in the browser and on the server. Success shows "Your message has been sent".
- **Messages page:** list with unread in bold, detail view, mark read or unread, delete with confirmation.
- **Contact page:** email and phone replace "Verify to view" after the captcha passes.
- **Code splitting:** admin screens load lazily, so the public bundle does not grow. The browser redirect for logged-out users is only a convenience; the server enforces access.

## 8. Configuration (`deploy/.env`)

`ADMIN_GITHUB_ID`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY`, `COOKIE_SECRET` (at least 32 random bytes), `CLIENT_IP_HEADER`. If a group is missing, that feature turns off and the public site still runs: no GitHub settings means no login; no Turnstile settings means contact details stay hidden. A `COOKIE_SECRET` that is missing or too short disables both login and captcha cookies. Defaults for timings are constants, not settings. The `.env.example` and README document each value and how to obtain it (GitHub OAuth app with callback `<SITE_URL>/api/auth/github/callback`; Cloudflare Turnstile widget).

## 9. Testing and delivery

- **Backend (fake GitHub and Turnstile clients behind interfaces):** wrong GitHub id; bad or missing `state`; expired, idle and logged-out sessions; cross-origin writes rejected; tampered and expired captcha cookies; contact details absent from cacheable, prerendered and unverified responses; placeholder substitution; the literal-leak guard (email, phone formats); rate limit; message validation and CRUD; migration test; OpenAPI snapshot.
- **Frontend:** Vitest and Testing Library for each new component and the form error states.
- **End-to-end:** a stub GitHub server (the GitHub base URLs are configurable) and Cloudflare's published always-pass Turnstile keys. Flows: login, edit, logout; verify and see contact; send and read a message. The CSP-violation tripwire keeps running, so a policy mistake with the Turnstile widget fails a test.
- **Docs:** README, system diagram and `docs/todo.md` updated (GitHub OAuth app, Turnstile widget, `COOKIE_SECRET` generation, enter real content through the editor).

## 10. Assumptions to confirm
- The owner registers a GitHub OAuth app and a Turnstile widget before first use.
- One admin only. Multiple admins, roles and passwords are not needed.
- Real contact details and resume text are entered through the editor after deploy.
