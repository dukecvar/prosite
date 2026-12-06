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

    subgraph FutureB["future - sub-project B"]
        Admin["Admin editor"]
        Captcha["Captcha and contact messages"]
    end

    subgraph FutureC["future - sub-project C"]
        Claude["Claude API"]
    end

    Browser --> Ingress
    Browser -. direct .-> Caddy
    Ingress --> Caddy
    Caddy --> Api
    Caddy --> Static
    Caddy --> Meta
    Api --> PG
    Meta --> PG
    App -.-> Claude
    Admin -.-> Api
    Captcha -.-> Api

    classDef future stroke-dasharray: 5 5,fill:#f4f4f4,color:#555;
    class Admin,Captcha,Claude future;
```

The browser reaches Caddy either directly (port-forward, or Caddy's automatic HTTPS) or through an optional tunnel or router layer. Which ingress to use is intentionally left open. Caddy reverse-proxies everything to the single Ktor app, which serves the JSON API, the built React files, and the per-route meta tags plus a prerendered About page. Only Caddy publishes host ports; Postgres is reachable only on the compose network and keeps its data in a named volume.

The dashed boxes are planned, not built. Sub-project B adds an admin editor, captcha and contact messages. Sub-project C adds the AI resume engine, which will call out from the app to the Claude API.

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
