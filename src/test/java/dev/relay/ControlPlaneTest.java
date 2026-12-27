package dev.relay;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(70)
class ControlPlaneTest {
    private static final String ORIGIN = "http://127.0.0.1:8080";
    private static final String SETUP = "setup-for-control-plane-test-only";
    private static final String PASSWORD = "a local test password";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir Path data;
    private ConfigurableApplicationContext app;
    private String base;

    @AfterEach void cleanUp() throws Exception {
        if (app != null) app.close();
        new ProcessBuilder(System.getenv().getOrDefault("RELAY_TMUX", "tmux"),
                "-S", data.resolve("tmux.sock").toString(), "kill-server")
                .redirectErrorStream(true).start().waitFor(5, TimeUnit.SECONDS);
    }

    @Test void ownerSetupCsrfRateLimitsAndLogout() throws Exception {
        start("12h");
        var client = new Browser();
        assertEquals(200, client.get("/api/health").statusCode());
        assertEquals(401, client.get("/api/host").statusCode());
        assertEquals("setup", client.bootstrap().get("phase").asString());
        assertEquals(403, client.post("/api/setup", credentials(SETUP), false).statusCode());
        assertEquals(403, client.post("/api/setup", credentials("incorrect"), true).statusCode());
        assertEquals(204, client.post("/api/setup", credentials(SETUP), true).statusCode());
        assertEquals(409, client.post("/api/setup", credentials(SETUP), true).statusCode());
        assertEquals("login", client.bootstrap().get("phase").asString());
        for (int attempt = 0; attempt < 8; attempt++) {
            assertEquals(401, client.post("/api/login", "username=owner&password=incorrect", true).statusCode());
        }
        assertEquals(429, client.post("/api/login", "username=owner&password=incorrect", true).statusCode());
        app.close();
        start("12h");
        var signedIn = new Browser();
        signedIn.login();
        assertTrue(signedIn.get("/api/host").body().contains("\"terminal\":true"));
        assertEquals(403, signedIn.post("/api/logout", "", false).statusCode());
        assertEquals(204, signedIn.post("/api/logout", "", true).statusCode());
        assertEquals(401, signedIn.get("/api/sessions").statusCode());
    }

    @Test void terminalIsolationResizePersistenceAndRevocation() throws Exception {
        start("12h");
        var owner = new Browser();
        owner.setupAndLogin();
        String first = owner.create("First shell");
        String second = owner.create("Second shell");
        assertEquals(409, owner.post("/api/sessions", "name=Over+limit", true).statusCode());
        var stranger = new Browser();
        assertEquals(401, stranger.get("/api/sessions").statusCode());
        assertEquals(403, stranger.request("DELETE", "/api/sessions/" + first, "", false).statusCode());
        stranger.bootstrap();
        assertEquals(401, stranger.request("DELETE", "/api/sessions/" + first, "", true).statusCode());
        assertThrows(CompletionException.class, () -> stranger.connect(first, ORIGIN, new Screen()));
        assertThrows(CompletionException.class, () -> owner.connect(first, "https://foreign.invalid", new Screen()));
        assertThrows(CompletionException.class, () -> owner.connect(first, null, new Screen()));
        assertThrows(CompletionException.class, () -> owner.connect("00000000-0000-0000-0000-000000000000", ORIGIN, new Screen()));

        var firstScreen = new Screen();
        var socket = owner.connect(first, ORIGIN, firstScreen);
        command(socket, "printf '\\n%s\\n' REA''DY");
        firstScreen.awaitText("READY");
        assertThrows(CompletionException.class, () -> owner.connect(first, ORIGIN, new Screen()));
        command(socket, "export RELAY_TEST_STATE=kept-$$");
        command(socket, "printf '\\n%s\\n' \"STATE:${RELAY_TEST_STATE}\"");
        firstScreen.awaitText("STATE:kept-");
        send(socket, ByteBuffer.wrap(new byte[]{1, 0, 93, 0, 27}));
        command(socket, "for i in 1 2 3 4 5; do s=$(stty size); [ \"$s\" = '27 93' ] && break; sleep .1; done; printf 'SIZE:%s\\n' \"$s\"");
        firstScreen.awaitText("SIZE:27 93");

        var secondScreen = new Screen();
        var other = owner.connect(second, ORIGIN, secondScreen);
        command(other, "printf '\\nISOLATED:%s\\n' \"${RELAY_TEST_STATE-unset}\"");
        secondScreen.awaitText("ISOLATED:unset");
        socket.sendClose(1000, "disconnect").join();
        assertTrue(firstScreen.closed.await(10, TimeUnit.SECONDS));

        app.close();
        start("12h");
        var afterRestart = new Browser();
        afterRestart.login();
        assertTrue(afterRestart.get("/api/sessions").body().contains(first));
        var resumedScreen = new Screen();
        var resumed = afterRestart.connect(first, ORIGIN, resumedScreen);
        command(resumed, "printf '\\nRESUMED:%s\\n' \"$RELAY_TEST_STATE\"");
        resumedScreen.awaitText("RESUMED:kept-");
        assertEquals(204, afterRestart.post("/api/logout", "", true).statusCode());
        assertTrue(resumedScreen.closed.await(8, TimeUnit.SECONDS));

        afterRestart.login();
        assertEquals(403, afterRestart.request("DELETE", "/api/sessions/" + first, "", false).statusCode());
        assertEquals(400, afterRestart.request("DELETE", "/api/sessions/" + first, "", true).statusCode());
        assertEquals(204, afterRestart.request("DELETE", "/api/sessions/" + first + "?confirm=true", "", true).statusCode());
        assertFalse(afterRestart.get("/api/sessions").body().contains(first));
        assertNotNull(afterRestart.create("Freed slot"));
    }

    @Test void expiryClosesAnIdleSocket() throws Exception {
        start("4s");
        var client = new Browser();
        client.setupAndLogin();
        String id = client.create("Expiry");
        var screen = new Screen();
        client.connect(id, ORIGIN, screen);
        assertTrue(screen.closed.await(10, TimeUnit.SECONDS));
        assertEquals(401, client.get("/api/sessions").statusCode());
    }

    @Test void clientWithoutAcknowledgmentsCannotAccumulateTerminalOutput() throws Exception {
        start("12h");
        var client = new Browser();
        client.setupAndLogin();
        String id = client.create("Backpressure");
        var paused = new Screen(false);
        var socket = client.connect(id, ORIGIN, paused);
        assertNotNull(paused.chunks.poll(5, TimeUnit.SECONDS));
        command(socket, "printf '\\n%s\\n' 'Still running'");
        assertTrue(paused.closed.await(17, TimeUnit.SECONDS));
        assertEquals(1013, paused.closeCode);
        assertTrue(paused.chunks.isEmpty(), "Only one unacknowledged message may be in flight");

        var resumed = new Screen();
        var reattached = client.connect(id, ORIGIN, resumed);
        command(reattached, "printf '\\n%s\\n' LIVE''PTY");
        resumed.awaitText("LIVEPTY");
    }

    @Test void projectsShowGitChangesAndStartShellsInTheRepository() throws Exception {
        var repo = Files.createDirectory(data.resolve("sample project"));
        git(repo, "init", "-b", "main");
        Files.writeString(repo.resolve("notes.txt"), "base\n");
        git(repo, "add", "notes.txt");
        git(repo, "-c", "user.name=Relay tests", "-c", "user.email=tests@relay.invalid", "commit", "-m", "Initial");
        Files.writeString(repo.resolve("notes.txt"), "changed\n");
        Files.writeString(repo.resolve("new.txt"), "new\n");
        Files.createSymbolicLink(data.resolve("outside"), Path.of("/tmp"));

        start("12h");
        var browser = new Browser();
        assertEquals(401, browser.get("/api/projects").statusCode());
        browser.setupAndLogin();
        assertEquals(400, browser.post("/api/projects", "path=outside", true).statusCode());
        var created = browser.post("/api/projects", "path=" + encode("sample project"), true);
        assertEquals(201, created.statusCode(), created.body());
        String id = JSON.readTree(created.body()).get("id").asString();
        assertEquals(409, browser.post("/api/projects", "path=" + encode(repo.toString()), true).statusCode());
        assertTrue(browser.get("/api/projects").body().contains("sample project"));
        String project = "/api/projects/" + id;
        var gitStatus = browser.get(project + "/status");
        assertEquals(200, gitStatus.statusCode(), gitStatus.body());
        var status = JSON.readTree(gitStatus.body());
        assertEquals("main", status.get("branch").asString());
        assertEquals(2, status.get("files").size());
        assertTrue(browser.get(project + "/diff?path=notes.txt").body().contains("+changed"));
        assertEquals(400, browser.get(project + "/diff?path=..%2Fnotes.txt").statusCode());
        git(repo, "add", "notes.txt");
        assertTrue(browser.get(project + "/diff?path=notes.txt&staged=true").body().contains("+changed"));

        var result = browser.post("/api/sessions", "name=Project+shell&projectId=" + id, true);
        assertEquals(201, result.statusCode(), result.body());
        var session = JSON.readTree(result.body());
        assertEquals(id, session.get("projectId").asString());
        var screen = new Screen();
        var socket = browser.connect(session.get("id").asString(), ORIGIN, screen);
        command(socket, "printf '\\nREPO:%s\\n' \"${PWD##*/}\"");
        screen.awaitText("REPO:sample project");
        assertEquals(400, browser.request("DELETE", project, "", true).statusCode());
        assertEquals(204, browser.request("DELETE", project + "?confirm=true", "", true).statusCode());
        command(socket, "printf '\\n%s\\n' STILL''RUNNING");
        screen.awaitText("STILLRUNNING");
        assertEquals("changed\n", Files.readString(repo.resolve("notes.txt")));
    }

    private static void git(Path repo, String... args) throws Exception {
        var command = new java.util.ArrayList<>(java.util.List.of("git", "-C", repo.toString()));
        command.addAll(java.util.List.of(args));
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        assertTrue(process.waitFor(5, TimeUnit.SECONDS));
        assertEquals(0, process.exitValue(), new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    private void start(String lifetime) throws Exception {
        Path token = data.resolve("setup-token");
        if (Files.notExists(token)) {
            Files.createFile(token, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.writeString(token, SETUP);
        }
        app = new SpringApplicationBuilder(RelayApplication.class)
                .web(WebApplicationType.SERVLET)
                .run("--server.port=0", "--relay.data-dir=" + data,
                        "--relay.origin=" + ORIGIN, "--relay.allow-insecure-loopback=true",
                        "--relay.login-lifetime=" + lifetime, "--relay.secure-cookie=false", "--relay.project-root=" + data,
                        "--relay.max-sessions=2", "--spring.main.banner-mode=off");
        base = "http://127.0.0.1:" + ((WebServerApplicationContext) app).getWebServer().getPort();
    }

    private static String credentials(String setup) {
        return "token=" + encode(setup) + "&password=" + encode(PASSWORD);
    }

    private static String encode(String input) { return URLEncoder.encode(input, StandardCharsets.UTF_8); }

    private static void command(WebSocket socket, String text) {
        byte[] bytes = (text + "\r").getBytes(StandardCharsets.UTF_8);
        send(socket, ByteBuffer.allocate(bytes.length + 1).put((byte) 0).put(bytes).flip());
    }

    private static void send(WebSocket socket, ByteBuffer frame) {
        synchronized (socket) {
            socket.sendBinary(frame, true).join();
        }
    }

    private final class Browser {
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager())
                .connectTimeout(Duration.ofSeconds(5)).build();
        private String csrf;

        HttpResponse<String> request(String method, String path, String form, boolean protectedRequest) throws Exception {
            var builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                    .method(method, HttpRequest.BodyPublishers.ofString(form));
            if (protectedRequest) builder.header("X-CSRF-TOKEN", csrf);
            if (!form.isBlank()) builder.header("Content-Type", "application/x-www-form-urlencoded");
            return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> get(String path) throws Exception { return request("GET", path, "", false); }

        HttpResponse<String> post(String path, String data, boolean csrf) throws Exception {
            return request("POST", path, data, csrf);
        }

        JsonNode bootstrap() throws Exception {
            var response = get("/api/bootstrap");
            assertEquals(200, response.statusCode());
            var json = JSON.readTree(response.body());
            csrf = json.get("csrf").asString();
            return json;
        }

        void setupAndLogin() throws Exception {
            bootstrap();
            assertEquals(204, post("/api/setup", credentials(SETUP), true).statusCode());
            login();
        }

        void login() throws Exception {
            bootstrap();
            assertEquals(204, post("/api/login", "username=owner&password=" + encode(PASSWORD), true).statusCode());
            assertEquals("ready", bootstrap().get("phase").asString());
        }

        String create(String name) throws Exception {
            var response = post("/api/sessions", "name=" + encode(name), true);
            assertEquals(201, response.statusCode(), response.body());
            return JSON.readTree(response.body()).get("id").asString();
        }

        WebSocket connect(String id, String origin, Screen screen) {
            var builder = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5));
            if (origin != null) builder.header("Origin", origin);
            return builder.buildAsync(URI.create(base.replace("http", "ws")
                    + "/ws/terminal?id=" + id + "&cols=80&rows=24"), screen).join();
        }
    }

    private static final class Screen implements WebSocket.Listener {
        private final LinkedBlockingQueue<String> chunks = new LinkedBlockingQueue<>();
        private final CountDownLatch closed = new CountDownLatch(1);
        private final boolean acknowledge;
        private String output = "";
        private int closeCode;

        Screen() { this(true); }

        Screen(boolean acknowledge) { this.acknowledge = acknowledge; }

        @Override public java.util.concurrent.CompletionStage<?> onBinary(WebSocket socket, ByteBuffer bytes, boolean last) {
            if (acknowledge && last && !socket.isOutputClosed()) send(socket, ByteBuffer.wrap(new byte[]{2}));
            chunks.add(StandardCharsets.UTF_8.decode(bytes).toString());
            socket.request(1);
            return null;
        }

        @Override public java.util.concurrent.CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
            closeCode = code;
            closed.countDown();
            return null;
        }

        void awaitText(String expected) throws InterruptedException {
            long deadline = System.nanoTime() + Duration.ofSeconds(8).toNanos();
            while (!output.contains(expected) && System.nanoTime() < deadline) {
                var chunk = chunks.poll(200, TimeUnit.MILLISECONDS);
                if (chunk != null) output += chunk;
            }
            assertTrue(output.contains(expected), () -> "Expected " + expected + " in " + output);
        }
    }
}
