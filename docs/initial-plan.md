# M0–M3 implementation plan

1. Establish Java 25/Gradle and Node/Vite builds, dependency locks and CI. Confirm the application packages its static app in one runnable JAR.
2. Test owner bootstrap, CSRF, bad login, expiry and logout in a running local app. Implement SQLite migration, bounded authentication, exact-origin policy and authenticated local host status.
3. Test real tmux/PTY behavior over WebSocket: unauthorized/origin rejection, resize, isolation, limits and reconnect. Implement reserved metadata, shell creation and PTY attachment lifecycle with bounded transport.
4. Build the React shell and xterm workspace. Exercise bootstrap, login, mobile navigation, terminal commands, disconnect/reconnect and offline PWA on browser engines. Review the diff, inspect verification artifacts and document unverified deployment/device behavior.
