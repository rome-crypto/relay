package dev.relay;

import org.apache.catalina.session.StandardManager;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.net.InetAddress;

@Configuration(proxyBeanMethods = false)
class LocalServer {
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> loopbackServer() {
        return factory -> {
            factory.setAddress(InetAddress.getLoopbackAddress());
            factory.addContextCustomizers(context -> {
                var sessions = new StandardManager();
                sessions.setPathname(null);
                sessions.setMaxActiveSessions(256);
                context.setManager(sessions);
            });
        };
    }
}
