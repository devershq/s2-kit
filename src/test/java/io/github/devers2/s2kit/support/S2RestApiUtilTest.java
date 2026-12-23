package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.http.HttpTimeoutException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;

import io.github.devers2.s2util.core.S2ThreadUtil;

/**
 * Methods, bodies, statuses, limits and what must not leak into messages.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 메서드·본문 종류·상태 코드·시간과 크기 제한, 메시지에 주소·비밀값이 새지 않는지 확인합니다.
 */
class S2RestApiUtilTest {

    private static final String JSON = "{\"msg\":\"say \\u0022hi\\u0022\"}";

    private static final byte[] LARGE = new byte[3_000_001];

    static {
        new Random(1).nextBytes(LARGE);
    }

    private HttpServer server;
    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<Headers> headers = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> uri = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/api", exchange -> {
            method.set(exchange.getRequestMethod());
            headers.set(exchange.getRequestHeaders());
            uri.set(exchange.getRequestURI().toString());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var path = exchange.getRequestURI().getPath();
            var response = JSON.getBytes(StandardCharsets.UTF_8);
            if (path.endsWith("/euckr")) {
                exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=\"EUC-KR\"");
                response = "한글".getBytes(Charset.forName("EUC-KR"));
            }
            if (path.endsWith("/large") || path.endsWith("/chunked")) {
                response = LARGE;
            }
            if (path.endsWith("/chunked")) {
                // 길이 0 = 길이를 알리지 않고 나눠 보낸다
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write(response);
            } else if (path.endsWith("/moved")) {
                exchange.getResponseHeaders().add("Location", "/api/target");
                exchange.sendResponseHeaders(302, -1);
            } else if (path.endsWith("/empty")) {
                exchange.sendResponseHeaders(204, -1);
            } else if (path.endsWith("/slow")) {
                // 헤더와 본문 일부만 보내고 멈춘다
                exchange.sendResponseHeaders(200, 100);
                exchange.getResponseBody().write(1);
                exchange.getResponseBody().flush();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            } else {
                exchange.sendResponseHeaders(path.endsWith("/missing") ? 404 : path.endsWith("/broken") ? 500 : 200, response.length);
                exchange.getResponseBody().write(response);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        release.countDown();
        server.stop(0);
        ((java.util.concurrent.ExecutorService) server.getExecutor()).shutdownNow();
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api";
    }

    @Test
    void responseBodyIsReturnedAsIs() throws IOException {
        var response = S2RestApiUtil.get(url()).query("q", "1").send();
        assertEquals(200, response.status());
        assertTrue(response.isSuccess());
        assertEquals(JSON, response.text(), "unicode escapes must not be decoded");
        assertArrayEquals(JSON.getBytes(StandardCharsets.UTF_8), response.bytes());
        assertEquals("한글", S2RestApiUtil.get(url() + "/euckr").send().text());
        assertEquals("", S2RestApiUtil.get(url() + "/empty").send().text());
    }

    @Test
    void everyMethodIsSent() throws IOException {
        for (var each : List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")) {
            S2RestApiUtil.request(each, url()).send();
            assertEquals(each, method.get());
        }
        S2RestApiUtil.delete(url()).json(Map.of("a", 1)).send();
        assertEquals("DELETE {\"a\":1}", method.get() + " " + body.get());
    }

    @Test
    void errorStatusesAndRedirectsAreReturnedNotThrown() throws IOException {
        var missing = S2RestApiUtil.get(url() + "/missing").send();
        assertEquals(404, missing.status());
        assertFalse(missing.isSuccess());
        assertEquals(JSON, missing.text(), "the error body is readable");
        assertEquals(500, S2RestApiUtil.post(url() + "/broken").send().status());

        var moved = S2RestApiUtil.get(url() + "/moved").bearer("token").send();
        assertEquals(302, moved.status());
        assertEquals("/api/target", moved.header("location"));
        assertEquals("/api/moved", uri.get(), "the redirect must not be followed");
    }

    @Test
    void formFieldsAreUrlEncoded() throws IOException {
        S2RestApiUtil.post(url()).form("a", "1+한").form("b", 2).form("b", 3).form("none", null).send();
        assertEquals("application/x-www-form-urlencoded", headers.get().getFirst("Content-Type"));
        assertEquals("a=1%2B%ED%95%9C&b=2&b=3", body.get());
    }

    @Test
    void filesAreSentAsMultipart(@TempDir Path folder) throws IOException {
        var file = Files.writeString(folder.resolve("한글.txt"), "디스크");
        S2RestApiUtil.post(url()).form("title", "제목")
                .file("files", "a\"\r\nX: 1.bin", "메모리".getBytes(StandardCharsets.UTF_8))
                .file("files", file)
                .send();
        var type = headers.get().getFirst("Content-Type");
        assertTrue(type.startsWith("multipart/form-data; boundary="), type);
        var line = "--" + type.substring(type.indexOf('=') + 1);
        assertEquals(line + "\r\nContent-Disposition: form-data; name=\"title\"\r\n\r\n제목\r\n"
                + line + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"a%22%0D%0AX: 1.bin\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n메모리\r\n"
                + line + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"한글.txt\"\r\n"
                + "Content-Type: text/plain\r\n\r\n디스크\r\n"
                + line + "--\r\n", body.get());
        assertNotNull(headers.get().getFirst("Content-Length"), "the length is known, so no chunked encoding");
    }

    @Test
    void jsonTextIsSentAsIsAndObjectsAreSerialized() throws IOException {
        S2RestApiUtil.put(url()).json(Map.of("이름", "값")).send();
        assertEquals("application/json", headers.get().getFirst("Content-Type"));
        assertEquals("{\"이름\":\"값\"}", body.get());
        S2RestApiUtil.post(url()).json("[1, 2]").header("content-type", "application/vnd.api+json").send();
        assertEquals("[1, 2]", body.get());
        assertEquals(List.of("application/vnd.api+json"), headers.get().get("Content-Type"));
    }

    @Test
    void requestHeadersAreSent() throws IOException {
        S2RestApiUtil.get(url()).bearer("old").bearer("token").header("X-Id", "7").send();
        assertEquals(List.of("Bearer token"), headers.get().get("Authorization"));
        assertEquals("7", headers.get().getFirst("X-Id"));
        assertNull(headers.get().getFirst("Upgrade"), "no h2c upgrade over plain HTTP");
    }

    @Test
    void queryEncodesEveryReservedCharacterInValues() throws IOException {
        // '+' left as is would reach the server as a space | '+' 를 그대로 두면 서버에서 공백이 됨
        S2RestApiUtil.get(url()).query("q", "a+b c&d=e/한").query("n", 7).query("none", null).send();
        assertEquals("/api?q=a%2Bb%20c%26d%3De%2F%ED%95%9C&n=7", uri.get());
        assertEquals("a%2Bb%40x.com%2F%2A-._~", S2RestApiUtil.encode("a+b@x.com/*-._~"));
    }

    /** An address already encoded is sent as it is, a raw one is encoded | 이미 인코딩된 주소는 그대로, 아닌 주소는 인코딩해서 보낸다 */
    @Test
    void theAddressIsEncodedOnlyOnce() throws IOException {
        S2RestApiUtil.get(url() + "/a%20b?q=%ED%95%9C&r=1%2B1").send();
        assertEquals("/api/a%20b?q=%ED%95%9C&r=1%2B1", uri.get());
        S2RestApiUtil.post(url() + "/한 글?q=100%&j={a}[0]|b").send();
        assertEquals("/api/%ED%95%9C%20%EA%B8%80?q=100%25&j=%7Ba%7D%5B0%5D%7Cb", uri.get());
        S2RestApiUtil.get(url() + "?a=1#top").query("b[]", "{x}").send();
        assertEquals("/api?a=1&b%5B%5D=%7Bx%7D", uri.get());
        S2RestApiUtil.get(url() + "?").query("b", 1).send();
        assertEquals("/api?b=1", uri.get());
    }

    @Test
    void theBodySizeIsLimited() throws IOException {
        var length = JSON.getBytes(StandardCharsets.UTF_8).length;
        assertEquals(JSON, S2RestApiUtil.get(url()).maxResponseBytes(length).send().text());
        var error = assertThrows(IOException.class, () -> S2RestApiUtil.get(url()).maxResponseBytes(length - 1).send());
        assertTrue(error.getMessage().contains("exceeds the limit"), error.getMessage());
    }

    /** 길이를 알려 준 응답과 나눠 온(chunked) 응답 모두 온전히 받고 크기도 제한한다 */
    @Test
    void largeBodiesArriveWhole() throws IOException {
        for (var path : List.of("/large", "/chunked")) {
            assertArrayEquals(LARGE, S2RestApiUtil.get(url() + path).send().bytes(), path);
            assertArrayEquals(LARGE, S2RestApiUtil.get(url() + path).maxResponseBytes(LARGE.length).send().bytes(), path);
            assertThrows(IOException.class, () -> S2RestApiUtil.get(url() + path).maxResponseBytes(LARGE.length - 1).send(), path);
        }
    }

    /** 공용 실행기의 작업이 부르다가 막히지 않고, 공용 실행기를 닫은 뒤에도 부를 수 있다 */
    @Test
    void callsWorkFromTheCommonExecutorAndAfterItIsShutDown() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            var calls = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 300; i++) {
                calls.add(S2ThreadUtil.getCommonExecutor().submit(() -> S2RestApiUtil.get(url()).send().status()));
            }
            for (var call : calls) {
                assertEquals(200, call.get());
            }
            S2ThreadUtil.shutdownCommonExecutor();
            assertEquals(200, S2RestApiUtil.get(url()).send().status());
        });
    }

    /** 놓은 뒤에도 진행 중인 호출은 끝까지 받고, 다시 부르면 새 클라이언트로 된다 */
    @Test
    void shutdownLetsRunningCallsFinishAndLaterCallsWork() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            var calls = new ArrayList<Future<byte[]>>();
            for (int i = 0; i < 40; i++) {
                calls.add(S2ThreadUtil.getCommonExecutor().submit(() -> S2RestApiUtil.get(url() + "/large").send().bytes()));
                if (i % 10 == 0) {
                    S2RestApiUtil.shutdown();
                    System.gc();
                }
            }
            for (var call : calls) {
                assertArrayEquals(LARGE, call.get());
            }
            S2RestApiUtil.shutdown();
            assertEquals(200, S2RestApiUtil.get(url()).send().status());
        });
    }

    /** 헤더를 받은 뒤 본문이 멈춰도 시간 제한이 걸린다 */
    @Test
    void theTimeoutCoversTheBody() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertThrows(HttpTimeoutException.class,
                () -> S2RestApiUtil.get(url() + "/slow").timeout(Duration.ofMillis(300)).send()));
    }

    @Test
    void anInterruptIsKept() {
        Thread.currentThread().interrupt();
        assertThrows(InterruptedIOException.class, () -> S2RestApiUtil.get(url() + "/slow").send());
        assertTrue(Thread.interrupted(), "the interrupt flag must stay set");
    }

    @Test
    void failuresAreIoExceptions(@TempDir Path folder) {
        var closed = "http://127.0.0.1:" + server.getAddress().getPort() + "/api";
        server.stop(0);
        assertThrows(IOException.class, () -> S2RestApiUtil.get(closed).send());
        var absent = folder.resolve("none.txt");
        assertThrows(IOException.class, () -> S2RestApiUtil.post(closed).file("f", absent).send());
    }

    @Test
    void formAndRawBodyDoNotMix() {
        assertThrows(IllegalStateException.class, () -> S2RestApiUtil.post(url()).form("a", 1).json("{}").send());
    }

    /** 주소·헤더 값은 메시지에 넣지 않는다 */
    @Test
    void messagesDoNotContainTheAddressOrHeaderValues() {
        for (var bad : List.of("ftp://host/secret", "/secret", "http:///secret", "http://ho st/secret", "http://[secret/")) {
            var error = assertThrows(IllegalArgumentException.class, () -> S2RestApiUtil.get(bad), bad);
            assertFalse(error.toString().contains("secret"), error.toString());
        }
        var header = assertThrows(IllegalArgumentException.class, () -> S2RestApiUtil.get(url()).bearer("secret\n"));
        assertFalse(header.toString().contains("secret"), header.toString());
        assertNull(header.getCause());
        var timeout = assertThrows(HttpTimeoutException.class,
                () -> S2RestApiUtil.get(url() + "/slow").query("k", "secret").timeout(Duration.ofMillis(200)).send());
        assertFalse(timeout.getMessage().contains("secret") || timeout.getMessage().contains("/slow"), timeout.getMessage());
    }
}
