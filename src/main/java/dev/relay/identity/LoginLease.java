package dev.relay.identity;

import jakarta.servlet.http.HttpSession;

import java.time.Duration;
import java.time.Instant;

public record LoginLease(String owner, Instant endsAt) {
    private static final String ATTRIBUTE = LoginLease.class.getName();

    static void start(HttpSession session, String owner, Duration lifetime) {
        session.setAttribute(ATTRIBUTE, new LoginLease(owner, Instant.now().plus(lifetime)));
    }

    public static LoginLease current(HttpSession session) {
        if (session == null) return null;
        try {
            if (session.getAttribute(ATTRIBUTE) instanceof LoginLease lease && Instant.now().isBefore(lease.endsAt())) {
                return lease;
            }
        } catch (IllegalStateException expired) {
            return null;
        }
        return null;
    }

    static boolean expired(HttpSession session) {
        try {
            return session != null && session.getAttribute(ATTRIBUTE) instanceof LoginLease lease
                    && !Instant.now().isBefore(lease.endsAt());
        } catch (IllegalStateException expired) {
            return false;
        }
    }
}
