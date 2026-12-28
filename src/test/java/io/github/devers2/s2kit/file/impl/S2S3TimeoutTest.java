package io.github.devers2.s2kit.file.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.devers2.s2kit.file.S2FileNotFoundException;
import io.github.devers2.s2util.exception.S2RuntimeException;

/** 연결은 받지만 아무 답도 하지 않는 저장소 — 부른 쪽이 정한 시간 안에 풀려나야 한다 */
class S2S3TimeoutTest {

    private ServerSocket silent;
    private final List<Socket> accepted = new CopyOnWriteArrayList<>();

    @BeforeEach
    void open() throws IOException {
        silent = new ServerSocket();
        silent.setReceiveBufferSize(8 * 1024); // 받는 쪽 버퍼가 금방 차서 보내는 쪽이 멈추게
        silent.bind(new java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        var acceptor = new Thread(() -> {
            try {
                while (true) {
                    accepted.add(silent.accept()); // 받기만 하고 읽지도 답하지도 않는다
                }
            } catch (IOException closed) {
                // 시험이 끝나 닫음
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();
    }

    @AfterEach
    void close() throws IOException {
        silent.close();
        for (var socket : accepted) {
            socket.close();
        }
    }

    private S2S3Options.Builder options() {
        return S2S3Options.builder().endpoint("http://127.0.0.1:" + silent.getLocalPort()).pathStyle(true).bucket("b").credentials("k", "s")
                .connectTimeout(Duration.ofMillis(300)).readTimeout(Duration.ofMillis(300));
    }

    @Test
    void readGivesUpAfterTheConfiguredAttempts() {
        try (var files = new S2S3FileManagerImpl(options().maxAttempts(2).build())) {
            var e = assertTimeoutPreemptively(Duration.ofSeconds(8), () -> assertThrows(S2RuntimeException.class, () -> files.readFile("img", "a.jpg")));
            assertFalse(e instanceof S2FileNotFoundException, "답이 없는 것은 파일이 없는 것이 아니다: " + e);
            assertEquals(2, accepted.size());
        }
    }

    /** 보내다가 막히면 답을 기다리는 시간 제한은 걸리지 않는다 — 크기에 맞춘 한도가 끊는다 */
    @Test
    void uploadThatStallsHalfwayIsCutOff() {
        var body = new byte[24 * 1024 * 1024];
        try (var engine = new S2S3Engine(options().maxAttempts(1).build(), 24 * 1024 * 1024)) {
            var started = System.nanoTime();
            assertTimeoutPreemptively(Duration.ofSeconds(12),
                    () -> assertThrows(S2RuntimeException.class, () -> engine.write(new ByteArrayInputStream(body), "img/a.jpg", "a.jpg", true)));
            var millis = Duration.ofNanos(System.nanoTime() - started).toMillis();
            assertTrue(millis >= 1000, "크기만큼(1초) 더 기다려야 한다: " + millis);
        }
    }

    @Test
    void keepsMoreIdleConnectionsUnlessTheApplicationDecided() {
        var before = System.getProperty("http.maxConnections");
        try {
            System.clearProperty("http.maxConnections");
            new S2S3Engine(options().build()).close();
            assertEquals("50", System.getProperty("http.maxConnections"));
            System.setProperty("http.maxConnections", "7");
            new S2S3Engine(options().build()).close();
            assertEquals("7", System.getProperty("http.maxConnections"));
        } finally {
            if (before == null) {
                System.clearProperty("http.maxConnections");
            } else {
                System.setProperty("http.maxConnections", before);
            }
        }
    }
}
