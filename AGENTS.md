# Relay engineering

- Read `STATUS.md` and the relevant part of `ROADMAP.md` before resuming.
- Work in complete vertical slices. Use the pinned upstream skills in `docs/SKILLS.md`.
- Run `./gradlew check`, `npm --prefix frontend ci`, and `npm --prefix frontend run check`.
- Build the integrated app with `npm --prefix frontend run build` then `./gradlew bootJar`.
- Run Playwright from `frontend/` after building the JAR. Use a disposable state directory and tmux socket.
- Keep HTTP on loopback; deploy through private Tailscale HTTPS. Never enable Funnel.
- Keep credentials, cookies, setup tokens, terminal content and verification artifacts out of Git and logs. Only curated screenshots from disposable demo data belong under `docs/media/`.
- Never run Relay as root. Don't change host services, firewall or VPN configuration during development.
- Do not imply endpoint restrictions sandbox terminals. Test authorization and resource limits using real transport.
