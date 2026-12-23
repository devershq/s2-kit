package io.github.devers2.s2kit.spring;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

import com.sun.net.httpserver.HttpServer;

/**
 * Raw response bodies, form vs multipart POST, and custom request headers.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 응답 본문을 가공하지 않는지, POST 가 폼/멀티파트를 고르는지, 요청 헤더가 전달되는지 확인합니다.
 */
class S2RestApiUtilTest {

    private HttpServer server;
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> query = new AtomicReference<>();
    private final AtomicReference<String> uri = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api", exchange -> {
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            query.set(exchange.getRequestURI().getRawQuery());
            uri.set(exchange.getRequestURI().toString());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            // A JSON string containing an escaped quote | 이스케이프된 따옴표가 든 JSON 문자열
            var response = "{\"msg\":\"say \\u0022hi\\u0022\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api";
    }

    @Test
    void responseBodyIsReturnedAsIs() {
        var result = S2RestApiUtil.callApi(url(), HttpMethod.GET, Map.entry("q", "1"));
        assertEquals("{\"msg\":\"say \\u0022hi\\u0022\"}", result, "unicode escapes must not be decoded");
    }

    @Test
    void postIsAFormWithoutFilesAndMultipartWithFiles() {
        S2RestApiUtil.callApi(url(), HttpMethod.POST, Map.entry("a", "1"), Map.entry("b", 2));
        assertTrue(contentType.get().startsWith("application/x-www-form-urlencoded"), contentType.get());
        assertEquals("a=1&b=2", body.get());

        var file = S2RestApiUtil.createInputStreamResource(new ByteArrayInputStream(new byte[] { 1, 2 }), "f.bin", 2);
        S2RestApiUtil.callApi(url(), HttpMethod.POST, Map.entry("a", "1"), Map.entry("file", file));
        assertTrue(contentType.get().startsWith("multipart/form-data"), contentType.get());
    }

    @Test
    void getEncodesEveryReservedCharacterInValues() {
        // '+' left as is would reach the server as a space | '+' 를 그대로 두면 서버에서 공백이 됨
        S2RestApiUtil.callApi(url(), HttpMethod.GET, Map.entry("q", "a+b c&d=e/한"), Map.entry("n", 7));
        assertEquals("q=a%2Bb%20c%26d%3De%2F%ED%95%9C&n=7", query.get());
    }

    @Test
    void requestHeadersAreSent() {
        var headers = new HttpHeaders();
        headers.setBearerAuth("token");
        S2RestApiUtil.callApi(url(), HttpMethod.GET, null, headers);
        assertEquals("Bearer token", authorization.get());
    }

    /** An address already encoded is sent as it is, a raw one is encoded | 이미 인코딩된 주소는 그대로, 아닌 주소는 인코딩해서 보낸다 */
    @Test
    void theAddressIsEncodedOnlyOnce() {
        for (var method : new HttpMethod[] { HttpMethod.GET, HttpMethod.POST }) {
            S2RestApiUtil.callApi(url() + "/a%20b?q=%ED%95%9C&r=1%2B1", method);
            assertEquals("/api/a%20b?q=%ED%95%9C&r=1%2B1", uri.get());
            S2RestApiUtil.callApi(url() + "/한 글?q=100%&j={a}[0]|b", method);
            assertEquals("/api/%ED%95%9C%20%EA%B8%80?q=100%25&j=%7Ba%7D%5B0%5D%7Cb", uri.get());
        }
        S2RestApiUtil.callApi(url() + "?a=1#top", HttpMethod.GET, Map.entry("b[]", "{x}"));
        assertEquals("/api?a=1&b%5B%5D=%7Bx%7D", uri.get());
        S2RestApiUtil.callApi(url() + "?", HttpMethod.GET, Map.entry("b", 1));
        assertEquals("/api?b=1", uri.get());
    }
}
