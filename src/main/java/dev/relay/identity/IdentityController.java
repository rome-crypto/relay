package dev.relay.identity;

import dev.relay.storage.StateDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.Principal;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

@RestController
final class IdentityController {
    private static final Logger AUDIT = LoggerFactory.getLogger("relay.audit");
    private final OwnerAccounts accounts;
    private final StateDirectory directory;
    private final PasswordEncoder passwords;
    private final AttemptBudget setupBudget = new AttemptBudget();

    IdentityController(OwnerAccounts accounts, StateDirectory directory, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.directory = directory;
        this.passwords = passwords;
    }

    @GetMapping("/api/bootstrap")
    Bootstrap bootstrap(CsrfToken csrf, Principal principal) {
        String phase = principal != null ? "ready" : accounts.initialized() ? "login" : "setup";
        return new Bootstrap(phase, csrf.getToken());
    }

    @PostMapping("/api/setup")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    synchronized void setup(@RequestParam String token, @RequestParam String password) {
        if (accounts.initialized()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Owner already exists");
        if (!setupBudget.take()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Try again in one minute");
        if (!validToken(token)) {
            AUDIT.warn("event=owner_setup outcome=rejected");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Setup token rejected");
        }
        if (password.length() < 12 || password.length() > 256 || password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a password of 12 to 256 characters");
        }
        if (!accounts.initialize(passwords.encode(password))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Owner already exists");
        }
        AUDIT.info("event=owner_setup outcome=created");
    }

    private boolean validToken(String supplied) {
        var file = directory.path("setup-token");
        try {
            if (!Files.isRegularFile(file, NOFOLLOW_LINKS) || Files.size(file) > 256
                    || !Files.getPosixFilePermissions(file, NOFOLLOW_LINKS).equals(PosixFilePermissions.fromString("rw-------"))) {
                throw new IOException("Setup file missing or invalid");
            }
            String expected = Files.readString(file).strip();
            if (expected.length() < 24) throw new IOException("Setup token is too short");
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Create the private setup token file first");
        }
    }

    record Bootstrap(String phase, String csrf) {}
}
