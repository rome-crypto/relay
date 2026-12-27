package dev.relay.terminal;

import dev.relay.RelaySettings;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration(proxyBeanMethods = false)
@EnableWebSocket
class TerminalWebSocketConfiguration implements WebSocketConfigurer {
    private final TerminalHandshake handshake;
    private final TerminalBridge bridge;
    private final RelaySettings settings;

    TerminalWebSocketConfiguration(TerminalHandshake handshake, TerminalBridge bridge, RelaySettings settings) {
        this.handshake = handshake;
        this.bridge = bridge;
        this.settings = settings;
    }

    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry routes) {
        routes.addHandler(bridge, "/ws/terminal").addInterceptors(handshake).setAllowedOrigins(settings.origin());
    }
}
