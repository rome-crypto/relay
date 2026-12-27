package dev.relay.terminal;

import dev.relay.RelaySettings;
import dev.relay.identity.LoginLease;
import dev.relay.sessions.ShellSessions;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
final class TerminalHandshake implements HandshakeInterceptor {
    static final String GRANT = TerminalHandshake.class.getName();
    private final String origin;
    private final ShellSessions shells;
    private final TerminalBridge bridge;

    TerminalHandshake(RelaySettings settings, ShellSessions shells, TerminalBridge bridge) {
        origin = settings.origin();
        this.shells = shells;
        this.bridge = bridge;
    }

    @Override public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                             WebSocketHandler handler, Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servlet)
                || !List.of(origin).equals(request.getHeaders().get("Origin"))) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }
        var http = servlet.getServletRequest();
        var session = http.getSession(false);
        var lease = LoginLease.current(session);
        if (lease == null || request.getPrincipal() == null || !lease.owner().equals(request.getPrincipal().getName())) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        UUID id;
        Size size;
        try {
            id = UUID.fromString(http.getParameter("id"));
            size = new Size(Integer.parseInt(http.getParameter("cols")), Integer.parseInt(http.getParameter("rows")));
        } catch (IllegalArgumentException | NullPointerException invalid) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }
        try {
            if (!shells.canAttach(lease.owner(), id)) {
                response.setStatusCode(HttpStatus.NOT_FOUND);
                return false;
            }
        } catch (ResponseStatusException unavailable) {
            response.setStatusCode(unavailable.getStatusCode());
            return false;
        }
        if (bridge.attached(id)) {
            response.setStatusCode(HttpStatus.CONFLICT);
            return false;
        }
        attributes.put(GRANT, new Grant(id, size, session, lease));
        return true;
    }

    @Override public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                         WebSocketHandler handler, Exception failure) {}

    record Grant(UUID id, Size size, HttpSession session, LoginLease lease) {
        boolean valid() { return LoginLease.current(session) == lease; }
    }

    record Size(int columns, int rows) {
        Size {
            if (columns < 2 || columns > 500 || rows < 2 || rows > 250) {
                throw new IllegalArgumentException("Invalid terminal dimensions");
            }
        }
    }
}
