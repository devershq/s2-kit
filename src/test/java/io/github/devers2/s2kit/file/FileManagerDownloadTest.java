package io.github.devers2.s2kit.file;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

import io.github.devers2.s2util.exception.S2RuntimeException;

/**
 * {@link FileManager#downloadRemoteFile}: one request, http(s) only, no escape from the save path.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 원격 파일 다운로드가 요청을 한 번만 보내고, http(s)만 받으며, 저장 경로를 벗어나지 않는지 확인합니다.
 */
class FileManagerDownloadTest {

    @TempDir
    Path dir;

    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/file", exchange -> {
            requests.incrementAndGet();
            var body = "content".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.getResponseHeaders().add("Content-Disposition",
                    "attachment; filename=\"fallback.txt\"; filename*=UTF-8''%ED%95%9C.txt");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/missing", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.createContext("/cut", exchange -> { // 크기를 1000 으로 알리고 도중에 끊는다
            exchange.sendResponseHeaders(200, 1000);
            exchange.getResponseBody().write(new byte[10]);
            exchange.getResponseBody().flush();
            exchange.close();
        });
        server.createContext("/unknown-size", exchange -> {
            exchange.sendResponseHeaders(200, 0); // chunked
            exchange.getResponseBody().write(new byte[100]);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    @Test
    void downloadsWithASingleRequest() throws IOException {
        var remote = FileManager.downloadRemoteFile(url("/file"), dir.toString(), "saved.txt");
        assertEquals(1, requests.get());
        assertEquals("content", Files.readString(dir.resolve("saved.txt")));
        assertEquals("한.txt", remote.getName());
        assertEquals(7, remote.getSize());
        assertTrue(remote.getContentType().startsWith("text/plain"));

        // Same rule as FileManager.writeFile: the saved file is not overwritten | writeFile 과 같은 규칙: 덮어쓰지 않음
        Files.writeString(dir.resolve("saved.txt"), "mine");
        assertThrows(S2RuntimeException.class, () -> FileManager.downloadRemoteFile(url("/file"), dir.toString(), "saved.txt"));
        assertEquals("mine", Files.readString(dir.resolve("saved.txt")));
    }

    @Test
    void rejectsNonHttpSchemesAndFailedResponses() throws IOException {
        var secret = Files.writeString(dir.resolve("secret.txt"), "secret");
        assertThrows(IllegalArgumentException.class,
                () -> FileManager.downloadRemoteFile(secret.toUri().toString(), dir.toString(), "copy.txt"));
        assertThrows(IllegalArgumentException.class,
                () -> FileManager.downloadRemoteFile("jar:file:/x.jar!/a", dir.toString(), "copy.txt"));
        assertFalse(Files.exists(dir.resolve("copy.txt")));

        assertThrows(S2RuntimeException.class, () -> FileManager.downloadRemoteFile(url("/missing"), dir.toString(), "m.txt"));
        assertFalse(Files.exists(dir.resolve("m.txt")));
    }

    @Test
    void saveNameCannotLeaveTheSavePath() {
        var save = dir.resolve("save");
        assertThrows(S2RuntimeException.class,
                () -> FileManager.downloadRemoteFile(url("/file"), save.toString(), "../escaped.txt"));
        assertFalse(Files.exists(dir.resolve("escaped.txt")));
    }

    // 연결이 끊겨도 HttpURLConnection 은 정상적인 끝으로 알려, 받다 만 파일이 성공으로 저장됐다
    @Test
    void aCutDownloadFailsAndLeavesNoFile() {
        var e = assertThrows(S2RuntimeException.class, () -> FileManager.downloadRemoteFile(url("/cut"), dir.toString(), "cut.bin"));
        assertTrue(e.getMessage().startsWith("Cannot download"), e.getMessage());
        assertFalse(Files.exists(dir.resolve("cut.bin")));
    }

    @Test
    void refusesMoreThanTheGivenSize() {
        for (var path : new String[] { "/file", "/unknown-size" }) {
            assertThrows(S2RuntimeException.class,
                    () -> FileManager.downloadRemoteFile(url(path), dir.toString(), "big.bin", null, 6), path);
            assertFalse(Files.exists(dir.resolve("big.bin")), path);
        }
        FileManager.downloadRemoteFile(url("/file"), dir.toString(), "exact.bin", null, 7);
        FileManager.downloadRemoteFile(url("/unknown-size"), dir.toString(), "exact2.bin", null, 100);
        assertTrue(Files.exists(dir.resolve("exact.bin")) && Files.exists(dir.resolve("exact2.bin")));
        assertThrows(IllegalArgumentException.class,
                () -> FileManager.downloadRemoteFile(url("/file"), dir.toString(), "n.bin", null, -1));
    }

    // 구현이 스트림을 닫기 전에 실패하면 원본 파일이 열린 채로 남았다
    @Test
    void writingALocalFileAlwaysClosesIt() throws IOException {
        var source = Files.writeString(dir.resolve("source.txt"), "x");
        var opened = new java.util.concurrent.atomic.AtomicReference<java.io.InputStream>();
        FileManager failing = new FileManager() {
            @Override
            public boolean isRemote() {
                return false;
            }

            @Override
            public long writeFile(java.io.InputStream data, String savePath, String saveName, boolean overwrite) {
                opened.set(data);
                throw new S2RuntimeException("refused");
            }

            @Override
            public java.io.InputStream readFile(String savePath, String saveName) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteFile(String savePath, String saveName) {
                throw new UnsupportedOperationException();
            }
        };
        assertThrows(S2RuntimeException.class, () -> failing.writeFile(source, "d", "n", false, null));
        assertThrows(IOException.class, () -> opened.get().read());
    }
}
