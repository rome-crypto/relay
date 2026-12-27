# Relay

**Your Linux development machine, within reach from your phone.**

[![Checks](https://github.com/rome-crypto/relay/actions/workflows/check.yml/badge.svg)](https://github.com/rome-crypto/relay/actions/workflows/check.yml)

Relay is a self-hosted workspace for checking a repository, reading a diff, and returning to an interactive shell without leaving the browser. The shell keeps running when you close the tab. Relay needs no LLM or paid infrastructure.

| From your phone | What Relay does |
|---|---|
| **Workspace → Add project** | Save a Linux Git checkout, check its branch, filter changed files, and switch between working-tree and staged diffs. |
| **Open project terminal** | Start a real PTY in the repository. Project terminals remain listed alongside their Git status. |
| **Disconnect → Reconnect** | Reattach to the running tmux shell, including after Relay restarts. |
| **Settings → Language** | Switch between English and Russian. Includes light/dark themes and an installable offline app shell. |

![Desktop project workspace showing a Git diff](docs/media/workspace-desktop.png)

The [mobile workspace](docs/media/workspace-mobile.png) uses the same Git data with a stacked layout. Both screenshots come from the Playwright demo repository.

## Install on Linux

Use Java 25, Node.js 22.13+, tmux, and Git on Debian or a comparable Linux distribution. Build locally:

```sh
npm --prefix frontend ci
npm --prefix frontend run build
./gradlew bootJar
install -D -m 0644 build/libs/relay.jar "$HOME/.local/lib/relay/relay.jar"
```

Run under an unprivileged account that has the same access you want to grant through Relay. Keep its state directory private and reasonably short (the absolute `tmux.sock` path must fit in 100 bytes).

```sh
export RELAY_DATA_DIR="$HOME/.local/share/relay"
install -d -m 0700 "$RELAY_DATA_DIR"
# On first installation only, from the host:
(umask 077; set -C; openssl rand -hex 32 > "$RELAY_DATA_DIR/setup-token")

# Replace this example with the exact Tailscale Serve origin, without a trailing slash.
export RELAY_ORIGIN=https://dev-host.example-tailnet.ts.net
java --enable-native-access=ALL-UNNAMED -jar "$HOME/.local/lib/relay/relay.jar"
```

Relay listens only on `127.0.0.1:8080` by default. If Tailscale is already connected and you want to expose Relay to authorized tailnet devices, run the following in a second host terminal. Check `tailscale serve status` first so you don't replace an existing route. Use an unused HTTPS port and include the port in `RELAY_ORIGIN` if it isn't 443.

```sh
tailscale serve http://127.0.0.1:8080
```

From an authorized device, visit the HTTPS URL displayed by Tailscale. Choose English or Russian on the sign-in screen or under **Settings**; Relay saves the choice in that browser. Enter the private setup token from the host to create the owner password. Remove `"$RELAY_DATA_DIR/setup-token"` after setup succeeds. On an iPhone, use Safari → Share → Add to Home Screen. In **Sessions**, start a terminal. Disconnect, then reconnect and check that `pwd`, shell variables, or ongoing work are still present.

See [deployment](docs/DEPLOYMENT.md) for running as a user service, updating, and setting up a separate HTTPS port.

### Try a reconnect

Add a Git checkout from **Workspace**, open a changed file, then choose **Open project terminal**. Run `export RELAY_DEMO=running` and disconnect. Return to the same terminal and run `printf 'resumed-%s\n' "$RELAY_DEMO"`: it prints `resumed-running`. The browser acceptance suite exercises real Git and tmux for this workflow.

## Security and operations

The Relay owner can execute arbitrary commands as the Relay Linux account. Its access includes the account's files, credentials, agents and any privileged groups, so use a separate user if those should be isolated. Docker socket access can confer root-equivalent privileges. Tailscale Serve is the HTTPS boundary; restrict it with tailnet policy and never use Funnel for this app. Relay does not accept a forwarded username as authentication.

The database holds the owner password digest and terminal metadata. Browser login uses an HttpOnly, SameSite cookie, CSRF protection and a 12-hour maximum lifetime. Signing out or restarting the app revokes browser access; terminal processes can keep running. Setup and sign-in attempts are limited per instance. Session creation/termination and connection events are written to the app log without terminal text or credentials.

`RELAY_MAX_SESSIONS` defaults to 8 (1–16 allowed). Transport is bounded: one attachment per shell, a bounded input queue, and one unacknowledged output chunk. This is not an OS process or memory sandbox. Shells can run arbitrary processes and should be governed by the host's account-level resource policy.

## Stop or uninstall

Stop the foreground `tailscale serve` and Relay commands with Ctrl-C. This stops browser access. To end Relay's tmux server and all of its shells, run `tmux -S "$RELAY_DATA_DIR/tmux.sock" kill-server`. Remove the installed JAR after stopping Relay. Keep the private data directory for a reinstall, or back it up and remove it to discard the owner and session metadata.

## Development

```sh
npm --prefix frontend ci
npm --prefix frontend run check
npm --prefix frontend run build
./gradlew check bootJar
(cd frontend && npx playwright install chromium webkit)
npm --prefix frontend test
```

Playwright needs browser OS libraries. On a dedicated development/CI machine where system changes are authorized, `npx playwright install --with-deps chromium webkit` installs them. Tests use disposable state directories and real tmux/PTYs. `RELAY_TMUX` can point at a project-local tmux executable. For a manually launched loopback-only browser smoke test, set `RELAY_ORIGIN=http://127.0.0.1:8080`, `RELAY_ALLOW_INSECURE_LOOPBACK=true` and `RELAY_SECURE_COOKIE=false`. Leave those insecure options off for deployment.

The backend is a modular Spring Boot app, with SQLite state, a separate local tmux server, and a binary WebSocket attaching xterm.js to each authorized PTY client. The service worker caches only the public app shell. See [architecture](ARCHITECTURE.md), [design](DESIGN.md) and [roadmap](ROADMAP.md).

## Limitations

Relay currently serves one owner and one Linux host. The Git workspace is read-only and supports standard checkouts with a `.git` directory. Linked worktrees, repository editing, background jobs, notifications, and dedicated coding-agent and container workflows are future milestones. Reconnecting redraws tmux's current screen; it does not restore the browser's old scrollback. Playwright covers iPhone-sized WebKit; installation and keyboard behavior on a physical iPhone still need verification.
