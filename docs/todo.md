# Things needed from Duke

## Content and assets
- [ ] **Profile and banner photos.** Replace the placeholders `frontend/public/img/profile.jpg` and `frontend/public/img/banner.jpg` (LinkedIn is login-walled, so they could not be fetched).
- [ ] **Real About, bio and summary text.** The seed is placeholder text.
- [ ] **Real brief and full resume markdown.**
- [ ] **Real name, titles and location** in the profile row.
- [ ] **Add the content in a new `V3__...sql` migration.** Do not edit `V2__seed.sql`: Flyway rejects an edited migration on any database that already applied it.
- [ ] **Real email and phone.** The seed holds `hidden@example.invalid` and a fake number. Sub-project A never serves them; B's editor (or a private migration) sets the real values.
- [ ] **DinkyLink URL**, once it is public. It currently has none, so it shows "not public yet".
- [ ] **LinkedIn and GitHub URLs**: confirm the seeded values are correct.

## Repo and hosting
- [ ] **Commit `docs/initial.md`.** It is staged in the main checkout and not part of this branch.
- [ ] **GHCR package visibility.** The first CI publish creates a private package. Make it public, or `docker login ghcr.io` on the host before `docker compose pull`.
- [ ] **Confirm the first GitHub Actions run is green.** The workflow has never run on GitHub.
- [ ] **Choose ingress** (Cloudflare Tunnel, port-forward or other), and set `SITE_ADDRESS`, `SITE_URL` and a real `POSTGRES_PASSWORD` in `deploy/.env` on the host.
- [ ] **Check memory on the 2015 MBP** with `docker stats` (about 215 MB total was measured on a dev machine).

## Decisions for later sub-projects
- [ ] B (admin, messages, captcha) and C (AI resume, visitor counter, bot detection) each need their own spec, plan and build.
