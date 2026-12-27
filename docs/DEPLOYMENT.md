# Linux deployment

Follow the [installation instructions](../README.md#install-on-linux) first. Use an unprivileged Relay user and an absolute state directory with mode `0700`. Authenticate with the Relay owner password even from within the tailnet.

## Private HTTPS

Relay serves HTTP on loopback. Keep the public-facing URL in `RELAY_ORIGIN`, including a non-default port. For example, when the operator intentionally allocates port 8443:

```sh
export RELAY_ORIGIN=https://dev-host.example-tailnet.ts.net:8443
tailscale serve --https=8443 http://127.0.0.1:8080
```

Check `tailscale serve status` before changing routes. Use `--bg` only if you intend Serve to retain this route after closing the terminal. Use tailnet policy to control who can reach the endpoint. Do not enable Funnel.

## Run a user service

Save `~/.config/systemd/user/relay.service` with the following content after substituting the actual paths and origin. `KillMode=process` allows Relay to clean up its attachments while leaving the tmux server running across application restarts.

```ini
[Unit]
Description=Relay development workspace

[Service]
Type=exec
Environment=RELAY_ORIGIN=https://dev-host.example-tailnet.ts.net
Environment=RELAY_DATA_DIR=%h/.local/share/relay
WorkingDirectory=%h
ExecStart=/usr/bin/java --enable-native-access=ALL-UNNAMED -jar %h/.local/lib/relay/relay.jar
UMask=0077
KillMode=process
Restart=on-failure
RestartSec=2s
TimeoutStopSec=15s

[Install]
WantedBy=default.target
```

```sh
systemctl --user daemon-reload
systemctl --user enable --now relay.service
systemctl --user status relay.service
```

For startup before login, a system administrator must enable lingering for the Relay account if it is not already enabled. `systemctl --user stop relay.service` stops Relay without deleting state or ending its existing tmux shells.

## Project workspace

`RELAY_PROJECT_ROOT` defaults to the Relay user's home directory. Set it to a smaller absolute directory to limit which Git checkouts Relay can register. In **Workspace → Add project**, enter a repository root or a path relative to `RELAY_PROJECT_ROOT`. A saved project is a shortcut; removing it leaves files and shells alone.

## Upgrade and remove

Stop Relay and back up its private state before upgrading; newer versions may migrate `relay.sqlite3` and an older JAR cannot read an unknown schema. Keep the corresponding old JAR and preserve permissions on both files. After replacing the JAR, start Relay and verify `/api/health` through your HTTPS origin.

To uninstall a user service, disable it with `systemctl --user disable --now relay.service`, remove its unit file, then reload the user manager. Remove only the Serve route you configured for Relay. To also end the Relay tmux server, run `tmux -S "$RELAY_DATA_DIR/tmux.sock" kill-server`. Keep or remove the private state directory independently of the installed JAR.
