# Status

The initial single-host slice is installed as the `relay.service` user unit. M0–M2 are verified, including access through private Tailscale Serve. M3 is browser-verified; physical iPhone installation remains pending.

- Owner setup, sign-in, CSRF, exact WebSocket Origin checks, session expiry/revocation, host capability detection, health and audit events are implemented.
- Real PTY streams support resizing, bounded input and acknowledgment-based backpressure. A shell survives browser disconnect and Java process restart.
- The PWA has four destinations, responsive terminal controls, theme preferences and a public-only offline shell. English and Russian are selectable before sign-in or in Settings.
- M4 includes saved Git projects, branch status, file filtering, staged and working-tree diffs, and project-linked terminals. Git preview does not edit repositories.
- The runnable JAR is `build/libs/relay.jar`. Install and uninstall steps are in `README.md`.

## Verification

- Debian 13, Java 25.0.2, Node 22.23.3, tmux 3.5a. Java, tmux and browser tools were run project-locally.
- `./gradlew check bootJar`: five passing JUnit integration tests, Java lint and a runnable JAR.
- `npm --prefix frontend ci`, `npm --prefix frontend run check`, `npm --prefix frontend run build`: passed.
- `npm --prefix frontend test`: eight passing Playwright tests across desktop Chromium and iPhone-sized WebKit, including Git previews, project terminals and language switching during a terminal session.
- A loopback TLS reverse-proxy smoke test verified HTTPS/WSS, authenticated terminal output and secure cookie flags. One local sample: 3.5 s to HTTPS health and 91 ms from terminal command submission to browser output; this is not a benchmark.

Next: verify Home Screen install and keyboard behavior on a physical iPhone, then add bounded file inspection and editing.
