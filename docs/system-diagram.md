# System diagram

## Deployment overview

```mermaid
flowchart LR
    Browser["Browser"]
    Ingress["Optional ingress: Cloudflare Tunnel or router port-forward"]

    subgraph Compose["Docker Compose stack"]
        Caddy["Caddy proxy - ports 80 and 443"]
        subgraph App["Ktor app - port 8080"]
            Api["API under /api/*"]
            Static["Static SPA files"]
            Meta["Meta injection and About prerender"]
        end
        PG[("Postgres 16 - named volume db-data")]
    end

    subgraph External["External services"]
        GitHub["GitHub OAuth"]
        Turnstile["Cloudflare Turnstile"]
    end

    subgraph FutureC["future - sub-project C"]
        Claude["Claude API"]
    end

    Browser --> Ingress
    Browser -->|widget script, iframe| Turnstile
    Browser -->|authorize redirect| GitHub
    Browser -. direct .-> Caddy
    Ingress --> Caddy
    Caddy --> Api
    Caddy --> Static
    Caddy --> Meta
    Api --> PG
    Meta --> PG
    Api --> GitHub
    Api --> Turnstile
    App -.-> Claude

    classDef future stroke-dasharray: 5 5,fill:#f4f4f4,color:#555;
    class Claude future;
```

The browser reaches Caddy either directly (port-forward, or Caddy's automatic HTTPS) or through an optional tunnel or router layer. Which ingress to use is intentionally left open. Caddy reverse-proxies everything to the single Ktor app, which serves the JSON API, the built React files, and the per-route meta tags plus a prerendered About page. Only Caddy publishes host ports; Postgres is reachable only on the compose network and keeps its data in a named volume.

The app also calls out to GitHub (admin login) and Cloudflare Turnstile (captcha verification); both are optional and off unless configured. The dashed box is planned, not built: sub-project C adds the AI resume engine, which will call out from the app to the Claude API.

## Page load request path

```mermaid
sequenceDiagram
    participant B as Browser
    participant C as Caddy
    participant A as Ktor app
    participant D as Postgres

    B->>C: GET /resume/brief
    C->>A: proxy request
    A->>A: inject meta tags into index.html, read once at startup
    A-->>B: HTML shell with title, description and canonical link
    B->>B: load JS bundle, SPA boots
    B->>C: GET /api/resumes/current/brief
    C->>A: proxy request
    A->>D: read content, cached in memory after first load
    A-->>B: resume markdown, rendered client-side
```

A deep link such as `/resume/brief` is answered by the app with the SPA shell, with meta tags already filled in so crawlers and link previews see correct titles. The SPA then boots and fetches the resume markdown from the API. Content is cached in memory in the app, so most requests do not hit Postgres.

## Admin login

```mermaid
sequenceDiagram
    participant B as Browser
    participant A as Ktor app
    participant G as GitHub
    participant D as Postgres

    B->>A: GET /api/auth/github/start
    A->>A: create state and PKCE verifier, set short-lived oauth_state cookie
    A-->>B: 302 to GitHub authorize URL (state, code challenge)
    B->>G: authorize and consent
    G-->>B: 302 to /api/auth/github/callback?code&state
    B->>A: GET /api/auth/github/callback
    A->>A: compare state with the cookie, then clear the cookie
    A->>G: exchange code and verifier for a token, read the user id
    G-->>A: GitHub user id
    A->>A: id must equal ADMIN_GITHUB_ID, otherwise 403
    A->>D: store session, token hash only (12h idle, 7d absolute)
    A-->>B: 302 to /, set session cookie
    B->>A: later API calls with the session cookie
    A->>D: validate session, refresh idle time
```

Login is only enabled when `ADMIN_GITHUB_ID`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` and `COOKIE_SECRET` are all set; otherwise both endpoints answer 404 `login_disabled`. Only the single configured GitHub user id is accepted. The browser holds a random session token; the database holds only its hash. Every non-GET request must also carry the exact site Origin.

## Captcha and contact details

```mermaid
sequenceDiagram
    participant B as Browser
    participant T as Cloudflare Turnstile
    participant A as Ktor app

    B->>A: GET /api/userinfo
    A-->>B: public profile, contact details withheld, plus the Turnstile site key
    B->>T: render widget, solve challenge
    T-->>B: one-time token
    B->>A: POST /api/captcha/verify with the token
    A->>T: siteverify with the secret key and client IP
    T-->>A: success
    A-->>B: set signed captcha_pass cookie, 24h
    B->>A: GET /api/userinfo and resumes again, with the cookie
    A-->>B: contact details filled in, Cache-Control private, no-store
    B->>A: POST /api/messages, with the cookie
    A-->>B: 201, limited to 5 per hour per client IP
```

The captcha is enabled when `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY` and `COOKIE_SECRET` are set. A valid `captcha_pass` cookie, or an admin session, makes a viewer verified; only verified viewers receive the email and phone (filled into the `{{email}}` and `{{phone}}` placeholders) and can send messages. The pass is signed with `COOKIE_SECRET` and expires after 24 hours.
