package dev.relay.identity;

import dev.relay.RelaySettings;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {
    private static final Logger AUDIT = LoggerFactory.getLogger("relay.audit");

    @Bean PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean SecurityFilterChain relaySecurity(HttpSecurity http, RelaySettings settings) throws Exception {
        var loginAttempts = new AttemptBudget();
        var csrf = new CookieCsrfTokenRepository();
        csrf.setCookieName(settings.secureCookie() ? "__Host-RELAY_CSRF" : "RELAY_CSRF");
        csrf.setHeaderName("X-CSRF-TOKEN");
        csrf.setCookieCustomizer(cookie -> cookie.path("/").secure(settings.secureCookie()).httpOnly(true).sameSite("Strict"));
        return http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/assets/**", "/relay.svg",
                                "/icon-192.png", "/icon-512.png", "/sw.js", "/manifest.webmanifest",
                                "/api/bootstrap", "/api/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/setup", "/api/login").permitAll()
                        .requestMatchers("/api/**", "/ws/**").hasRole("OWNER")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((req, res, failure) -> res.setStatus(401)))
                .csrf(config -> config.csrfTokenRepository(csrf))
                .requestCache(cache -> cache.disable())
                .headers(headers -> {
                    headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                            "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                                    + "img-src 'self'; font-src 'self'; connect-src 'self' "
                                    + settings.origin().replaceFirst("^http", "ws")
                                    + "; manifest-src 'self'; worker-src 'self'; form-action 'self'; "
                                    + "base-uri 'none'; frame-ancestors 'none'"));
                    headers.addHeaderWriter(new StaticHeadersWriter("Referrer-Policy", "no-referrer"));
                    if (settings.origin().startsWith("https:")) {
                        headers.addHeaderWriter(new StaticHeadersWriter("Strict-Transport-Security", "max-age=31536000"));
                    }
                })
                .addFilterBefore(new ExpiryFilter(), SecurityContextHolderFilter.class)
                .addFilterBefore(new LoginRateFilter(loginAttempts), UsernamePasswordAuthenticationFilter.class)
                .formLogin(form -> form.loginPage("/").loginProcessingUrl("/api/login")
                        .successHandler((req, res, auth) -> {
                            LoginLease.start(req.getSession(), auth.getName(), settings.loginLifetime());
                            loginAttempts.reset();
                            AUDIT.info("event=login outcome=accepted");
                            res.setStatus(204);
                        })
                        .failureHandler((req, res, failure) -> {
                            AUDIT.warn("event=login outcome=rejected");
                            res.setStatus(401);
                        }))
                .logout(logout -> logout.logoutUrl("/api/logout").deleteCookies("RELAY_SESSION")
                        .logoutSuccessHandler((req, res, auth) -> {
                            if (auth != null) AUDIT.info("event=logout outcome=revoked");
                            res.setStatus(204);
                        }))
                .build();
    }

    private static final class ExpiryFilter extends OncePerRequestFilter {
        @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                                  FilterChain chain) throws ServletException, IOException {
            var session = request.getSession(false);
            if (LoginLease.expired(session)) {
                try {
                    session.invalidate();
                } catch (IllegalStateException alreadyRevoked) {
                    // A concurrent request already invalidated this session.
                }
            }
            chain.doFilter(request, response);
        }
    }

    private static final class LoginRateFilter extends OncePerRequestFilter {
        private final AttemptBudget attempts;

        private LoginRateFilter(AttemptBudget attempts) { this.attempts = attempts; }

        @Override protected boolean shouldNotFilter(HttpServletRequest request) {
            return !"POST".equals(request.getMethod()) || !"/api/login".equals(request.getServletPath());
        }

        @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                                  FilterChain chain) throws ServletException, IOException {
            if (!attempts.take()) {
                response.setHeader("Retry-After", "60");
                response.setStatus(429);
                return;
            }
            String password = request.getParameter("password");
            if (password == null || password.length() > 256) {
                response.setStatus(401);
                return;
            }
            chain.doFilter(request, response);
        }
    }
}
