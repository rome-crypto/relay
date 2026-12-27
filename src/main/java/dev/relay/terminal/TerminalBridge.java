package dev.relay.terminal;

import com.pty4j.PtyProcess;
import com.pty4j.WinSize;
import dev.relay.sessions.Tmux;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

@Component
final class TerminalBridge extends BinaryWebSocketHandler {
    private static final Logger AUDIT = LoggerFactory.getLogger("relay.audit");
    private static final int CHUNK = 8192;
    private static final CloseStatus BUSY = new CloseStatus(1013, "Terminal is already attached");
    private static final CloseStatus REVOKED = new CloseStatus(1008, "Sign-in expired");
    private static final CloseStatus BACKPRESSURE = new CloseStatus(1013, "Terminal connection is too slow");
    private final ConcurrentHashMap<UUID, Attachment> attached = new ConcurrentHashMap<>();
    private final Tmux tmux;

    TerminalBridge(Tmux tmux) { this.tmux = tmux; }

    boolean attached(UUID id) { return attached.containsKey(id); }

    @Override public void afterConnectionEstablished(WebSocketSession socket) throws IOException {
        var grant = (TerminalHandshake.Grant) socket.getAttributes().get(TerminalHandshake.GRANT);
        if (grant == null || !grant.valid()) {
            socket.close(REVOKED);
            return;
        }
        socket.setBinaryMessageSizeLimit(CHUNK + 1);
        socket.setTextMessageSizeLimit(64);
        if (socket instanceof NativeWebSocketSession nativeSocket) {
            var session = nativeSocket.getNativeSession(jakarta.websocket.Session.class);
            if (session != null) {
                session.setMaxIdleTimeout(50_000);
                session.getUserProperties().put("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", 4_000L);
            }
        }
        var connection = new Attachment(socket, grant);
        if (attached.putIfAbsent(grant.id(), connection) != null) {
            socket.close(BUSY);
            return;
        }
        try {
            connection.start();
        } catch (IOException | RuntimeException failure) {
            AUDIT.warn("event=terminal_attach outcome=failed session={}", grant.id());
            connection.close(CloseStatus.SERVER_ERROR);
        }
    }

    @Override protected void handleBinaryMessage(WebSocketSession socket, BinaryMessage message) {
        var connection = attachment(socket);
        if (connection != null) connection.receive(message.getPayload());
    }

    @Override public void handleTransportError(WebSocketSession socket, Throwable failure) {
        var connection = attachment(socket);
        if (connection != null) connection.close(CloseStatus.SERVER_ERROR);
    }

    @Override public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
        var connection = attachment(socket);
        if (connection != null) connection.close(status);
    }

    private Attachment attachment(WebSocketSession socket) {
        var grant = (TerminalHandshake.Grant) socket.getAttributes().get(TerminalHandshake.GRANT);
        if (grant == null) return null;
        var connection = attached.get(grant.id());
        return connection != null && connection.socket == socket ? connection : null;
    }

    @Scheduled(fixedDelay = 1000)
    void expireAttachments() {
        attached.values().forEach(connection -> {
            if (!connection.grant.valid()) connection.close(REVOKED);
        });
    }

    @PreDestroy void shutdown() {
        attached.values().forEach(connection -> connection.close(CloseStatus.GOING_AWAY));
    }

    private final class Attachment {
        private final WebSocketSession socket;
        private final TerminalHandshake.Grant grant;
        private final ArrayBlockingQueue<ByteBuffer> input = new ArrayBlockingQueue<>(16);
        private final Semaphore acknowledged = new Semaphore(0);
        private final AtomicBoolean expectingAck = new AtomicBoolean();
        private final AtomicBoolean closed = new AtomicBoolean();
        private final ReentrantLock send = new ReentrantLock();
        private volatile PtyProcess process;

        Attachment(WebSocketSession socket, TerminalHandshake.Grant grant) {
            this.socket = socket;
            this.grant = grant;
        }

        void start() throws IOException {
            process = tmux.attach(grant.id(), grant.size().columns(), grant.size().rows());
            if (closed.get()) {
                process.destroyForcibly();
                return;
            }
            Thread.ofPlatform().daemon().name("relay-pty-read").start(this::readPty);
            Thread.ofPlatform().daemon().name("relay-pty-write").start(this::writePty);
            AUDIT.info("event=terminal_attach outcome=connected session={}", grant.id());
        }

        void receive(ByteBuffer frame) {
            if (!grant.valid()) {
                close(REVOKED);
                return;
            }
            if (closed.get()) return;
            int length = frame.remaining();
            if (length == 1 && frame.get(frame.position()) == 2 && expectingAck.compareAndSet(true, false)) {
                acknowledged.release();
                return;
            }
            if (length < 1 || length > CHUNK + 1) {
                close(CloseStatus.BAD_DATA);
                return;
            }
            var copy = ByteBuffer.allocate(length).put(frame).flip();
            if (!input.offer(copy)) close(BACKPRESSURE);
        }

        private void readPty() {
            CloseStatus end = new CloseStatus(1000, "Terminal detached");
            try (var stream = process.getInputStream()) {
                byte[] buffer = new byte[CHUNK];
                int count;
                while (!closed.get() && (count = stream.read(buffer)) != -1) {
                    if (count == 0) continue;
                    if (!grant.valid()) {
                        end = REVOKED;
                        break;
                    }
                    expectingAck.set(true);
                    send(new BinaryMessage(buffer, 0, count, true));
                    if (!acknowledged.tryAcquire(12, TimeUnit.SECONDS)) {
                        end = BACKPRESSURE;
                        break;
                    }
                }
            } catch (IOException failure) {
                if (process.isAlive()) end = CloseStatus.SERVER_ERROR;
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                end = CloseStatus.GOING_AWAY;
            } finally {
                close(end);
            }
        }

        private void writePty() {
            try (var stream = process.getOutputStream()) {
                while (!closed.get()) {
                    ByteBuffer frame = input.poll(1, TimeUnit.SECONDS);
                    if (frame == null) continue;
                    if (!grant.valid()) {
                        close(REVOKED);
                        return;
                    }
                    byte operation = frame.get();
                    int remaining = frame.remaining();
                    if (operation == 0 && remaining > 0) {
                        stream.write(frame.array(), frame.position(), remaining);
                        stream.flush();
                    } else if (operation == 1 && remaining == 4) {
                        var size = new TerminalHandshake.Size(Short.toUnsignedInt(frame.getShort()),
                                Short.toUnsignedInt(frame.getShort()));
                        process.setWinSize(new WinSize(size.columns(), size.rows()));
                    } else if (operation == 3 && remaining == 0) {
                        send(new TextMessage("alive"));
                    } else {
                        close(CloseStatus.BAD_DATA);
                        return;
                    }
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                close(CloseStatus.GOING_AWAY);
            } catch (IllegalArgumentException invalid) {
                close(CloseStatus.BAD_DATA);
            } catch (IOException | RuntimeException failure) {
                close(CloseStatus.SERVER_ERROR);
            }
        }

        private void send(WebSocketMessage<?> message) throws IOException {
            send.lock();
            try {
                if (!closed.get()) socket.sendMessage(message);
            } finally {
                send.unlock();
            }
        }

        void close(CloseStatus status) {
            if (!closed.compareAndSet(false, true)) return;
            if (process != null) process.destroyForcibly();
            input.clear();
            acknowledged.release();
            attached.remove(grant.id(), this);
            try {
                if (socket.isOpen()) socket.close(status);
            } catch (IOException ignored) {
                // The connection is already gone.
            }
            AUDIT.info("event=terminal_detach session={} code={}", grant.id(), status.getCode());
        }
    }
}
