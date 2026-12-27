package dev.relay.identity;

import java.time.Duration;

final class AttemptBudget {
    private static final long WINDOW = Duration.ofMinutes(1).toNanos();
    private long started = System.nanoTime();
    private int used;

    synchronized boolean take() {
        long now = System.nanoTime();
        if (now - started >= WINDOW) {
            started = now;
            used = 0;
        }
        if (used == 8) return false;
        used++;
        return true;
    }

    synchronized void reset() {
        used = 0;
        started = System.nanoTime();
    }
}
