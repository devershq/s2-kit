/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2026 devers2 (이승수, Daejeon, Korea)
 * Contact: eseungsu.dev@gmail.com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * For more information, please see the LICENSE file in the root directory.
 */
package io.github.devers2.s2kit.support;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.lang.ref.SoftReference;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLConnection;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.github.devers2.s2util.core.S2ThreadUtil;
import io.github.devers2.s2util.json.S2JsonUtil;
import io.github.devers2.s2util.log.S2LogManager;
import io.github.devers2.s2util.log.S2Logger;

/**
 * Calls REST APIs with the JDK {@link HttpClient}. It uses no Spring type, so it behaves the same with any Spring version
 * and without Spring.
 * <ul>
 * <li>Every HTTP method; form, multipart, JSON and raw bodies.</li>
 * <li>Every answer comes back as a {@link Response}, 4xx and 5xx included. Only a request that got no complete answer
 * throws an {@link IOException}.</li>
 * <li>The timeout covers the whole call, from connecting to the last byte of the body, and the body size is limited.</li>
 * <li>Redirects are not followed: a 3xx is returned as it is, so a credential header never goes to another server.</li>
 * <li>Logs and exception messages made here contain the host only, never the path, query or header values.</li>
 * </ul>
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * JDK {@link HttpClient} 로 REST API 를 호출합니다. Spring 타입을 쓰지 않으므로 Spring 버전과 상관없이, Spring 이 없어도 똑같이 동작합니다.
 * <ul>
 * <li>모든 HTTP 메서드, 폼·파일(multipart)·JSON·원본 본문을 지원합니다.</li>
 * <li>응답은 4xx·5xx 도 예외가 아니라 {@link Response} 로 돌려줍니다. 응답을 끝까지 받지 못했을 때만 {@link IOException} 을 던집니다.</li>
 * <li>시간 제한은 연결부터 본문을 다 받을 때까지 전체에 걸리고, 응답 본문 크기도 제한합니다.</li>
 * <li>리다이렉트는 따라가지 않고 3xx 를 그대로 돌려줍니다(인증 헤더가 다른 서버로 넘어가지 않게).</li>
 * <li>여기서 남기는 로그와 예외 메시지에는 호스트만 넣고 경로·쿼리·헤더 값은 넣지 않습니다.</li>
 * </ul>
 *
 * <pre>{@code
 * S2RestApiUtil.Response response = S2RestApiUtil.get("https://api.example.com/users")
 *         .query("page", 1)
 *         .bearer(token)
 *         .send();
 * if (response.isSuccess()) {
 *     UserPage page = S2JsonUtil.fromJson(response.text(), UserPage.class);
 * }
 *
 * // 경로에 넣는 값은 encode 로 감쌉니다
 * int status = S2RestApiUtil.delete("https://api.example.com/users/" + S2RestApiUtil.encode(email)).bearer(token).send().status();
 *
 * // 파일 올리기 (multipart/form-data)
 * S2RestApiUtil.post(url).form("title", "보고서").file("files", Path.of("a.pdf")).file("files", "b.txt", bytes).send();
 * }</pre>
 *
 * @author devers2
 * @since 2025. 01. 09.
 */
public final class S2RestApiUtil {

    private static final S2Logger logger = S2LogManager.getLogger(S2RestApiUtil.class);

    /** 따로 정하지 않았을 때의 전체 시간 제한 */
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);
    /** 따로 정하지 않았을 때의 응답 본문 크기 제한(10MB) */
    public static final int DEFAULT_MAX_RESPONSE_BYTES = 10 * 1024 * 1024;

    /** URL 에 그대로 쓸 수 있는 글자 (영문·숫자 밖). '[' ']' 는 서버 주소(IPv6)에서만 그대로 둔다. */
    private static final String URL_CHARS = "-._~:/?@!$&'()*+,;=";

    private S2RestApiUtil() {}

    /**
     * 처음 호출할 때 만든다 — {@link #encode} 만 쓰는 곳에서 HTTP 클라이언트 스레드를 띄우지 않게.
     * JDK 21 이하에서는 HttpClient 의 내부 스레드가 만든 쪽의 클래스 로더를 붙들고, 그 스레드는 HttpClient 를 아무도 참조하지 않아야 끝난다.
     * 정적 필드로 직접 붙들면 WAR 를 재배포할 때마다 옛 앱이 메모리에 남으므로, 쓰지 않으면 풀리는 SoftReference 로 둔다.
     */
    private static final class ClientHolder {
        private static volatile SoftReference<HttpClient> reference = new SoftReference<>(null);

        private static HttpClient get() {
            var client = reference.get();
            if (client == null) {
                synchronized (ClientHolder.class) {
                    client = reference.get();
                    if (client == null) {
                        client = create();
                        reference = new SoftReference<>(client);
                    }
                }
            }
            return client;
        }

        private static void release() {
            synchronized (ClientHolder.class) {
                reference = new SoftReference<>(null);
            }
        }

        private static HttpClient create() {
            var builder = HttpClient.newBuilder().connectTimeout(DEFAULT_TIMEOUT).followRedirects(HttpClient.Redirect.NEVER);
            if (S2ThreadUtil.isVirtualSupported()) {
                // 동시 호출이 많을 때 처리량이 늘어난다. 공용 실행기는 쓰지 않는다 — shutdownCommonExecutor() 로 닫히면 뒤의 호출이 모두 실패하고,
                // 동시 실행 상한을 정한 앱에서는 응답을 기다리는 작업이 자리를 다 차지해 서로 막힐 수 있다
                builder.executor(S2ThreadUtil.newExecutor(0));
            }
            return builder.build();
        }
    }

    /**
     * Starts a GET request.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * GET 요청을 만듭니다.
     *
     * @param url 호출할 주소(http·https) — {@link #request} 참고
     * @return 요청
     */
    public static Request get(String url) {
        return request("GET", url);
    }

    /**
     * Starts a POST request.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * POST 요청을 만듭니다.
     *
     * @param url 호출할 주소(http·https) — {@link #request} 참고
     * @return 요청
     */
    public static Request post(String url) {
        return request("POST", url);
    }

    /**
     * Starts a PUT request.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * PUT 요청을 만듭니다.
     *
     * @param url 호출할 주소(http·https) — {@link #request} 참고
     * @return 요청
     */
    public static Request put(String url) {
        return request("PUT", url);
    }

    /**
     * Starts a PATCH request.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * PATCH 요청을 만듭니다.
     *
     * @param url 호출할 주소(http·https) — {@link #request} 참고
     * @return 요청
     */
    public static Request patch(String url) {
        return request("PATCH", url);
    }

    /**
     * Starts a DELETE request.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * DELETE 요청을 만듭니다.
     *
     * @param url 호출할 주소(http·https) — {@link #request} 참고
     * @return 요청
     */
    public static Request delete(String url) {
        return request("DELETE", url);
    }

    /**
     * Starts a request with any HTTP method. Only characters a URL cannot contain are encoded; parts already encoded
     * ({@code %20}) stay as they are. Wrap a value put into the path with {@link #encode}.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * HTTP 메서드를 정해 요청을 만듭니다. 주소는 URL 에 쓸 수 없는 글자(한글, 공백 등)만 인코딩하고 이미 인코딩된 부분({@code %20} 등)은 그대로 둡니다.
     * 경로에 넣는 값은 {@code /}·{@code ?} 등이 들 수 있으므로 {@link #encode} 로 감쌉니다.
     * <p>
     * 사용자가 넣은 주소를 그대로 부르면 서버가 내부망으로도 요청을 보내게 됩니다. 그런 주소는 부르기 전에 허용한 호스트인지 확인합니다.
     * </p>
     *
     * @param method HTTP 메서드(GET, POST, PUT, PATCH, DELETE, HEAD 등)
     * @param url    호출할 주소(http·https)
     * @return 요청
     * @throws IllegalArgumentException 주소가 http·https 가 아니거나 호스트가 없거나, 쓸 수 없는 메서드
     */
    public static Request request(String method, String url) {
        return new Request(method, url);
    }

    /**
     * Lets go of the shared HTTP client so its thread and connections end. Call it when a web application stops but the JVM
     * keeps running (WAR redeployment): on JDK 21 and below the thread would otherwise keep the old application in memory
     * until the garbage collector drops the idle client. Calls in progress finish, and a later call starts a new client.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 함께 쓰는 HTTP 클라이언트를 놓아 내부 스레드와 연결이 끝나게 합니다. JVM 은 두고 웹 앱만 멈출 때(WAR 재배포) 부릅니다
     * (Spring 은 {@code @PreDestroy}, 서블릿은 {@code ServletContextListener.contextDestroyed}). 부르지 않으면 JDK 21 이하에서는
     * 쓰지 않는 클라이언트를 가비지 컬렉터가 치울 때까지 옛 앱이 메모리에 남습니다. 진행 중인 호출은 끝까지 가고, 다시 호출하면 새로 만듭니다.
     */
    public static void shutdown() {
        ClientHolder.release();
    }

    /**
     * Percent-encodes a value for a URL path segment or query. Everything but letters, digits and {@code - . _ ~} is encoded.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 주소의 경로 한 칸이나 쿼리에 넣을 값을 인코딩합니다. 영문·숫자와 {@code - . _ ~} 밖의 글자는 모두 인코딩합니다.
     * '+' 를 그대로 두면 서버가 공백으로 읽습니다(예: "a+b" → "a b").
     *
     * @param value 값
     * @return 인코딩한 값
     */
    public static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
    }

    /**
     * URL 에 쓸 수 없는 글자(한글, 공백, 중괄호, 뒤에 16진수 두 자리가 없는 '%' 등)만 인코딩한다. 이미 인코딩된 부분은 그대로 둔다.
     * '#' 뒤는 서버로 보내지 않는 부분이라 뺀다.
     */
    private static String encodeUrl(String url) {
        var hash = url.indexOf('#');
        if (hash >= 0) {
            url = url.substring(0, hash);
        }
        var schemeEnd = url.indexOf("://");
        var hostEnd = 0;
        if (schemeEnd >= 0) {
            hostEnd = schemeEnd + 3;
            while (hostEnd < url.length() && "/?".indexOf(url.charAt(hostEnd)) < 0) {
                hostEnd++;
            }
        }
        var encoded = new StringBuilder(url.length() + 16);
        for (int i = 0; i < url.length();) {
            var codePoint = url.codePointAt(i);
            var next = i + Character.charCount(codePoint);
            var keep = codePoint < 128 && (Character.isLetterOrDigit(codePoint) || URL_CHARS.indexOf(codePoint) >= 0)
                    || codePoint == '%' && i + 2 < url.length() && Character.digit(url.charAt(i + 1), 16) >= 0
                            && Character.digit(url.charAt(i + 2), 16) >= 0
                    || i < hostEnd && (codePoint == '[' || codePoint == ']');
            encoded.append(keep ? url.substring(i, next) : encode(url.substring(i, next)));
            i = next;
        }
        return encoded.toString();
    }

    /** 주소를 URI 로 바꾼다. JDK 예외 메시지에는 주소 전체가 들어가므로 여기서 먼저 확인해 주소 없이 알린다. */
    private static URI toUri(String url) {
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid URL: " + e.getReason());
        }
        var scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme) || uri.getHost() == null) {
            throw new IllegalArgumentException("URL must be an absolute http or https URL with a host");
        }
        return uri;
    }

    /** 폼·multipart 의 한 칸. file 이 아니면 value 만 있다. */
    private record Part(String name, String value, String filename, byte[] bytes, Path path) {
        boolean isFile() {
            return filename != null;
        }
    }

    /**
     * One request being built. Not thread-safe; make a new one for each call.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 만들고 있는 요청 하나. 여러 스레드가 함께 쓰지 않고, 호출마다 새로 만듭니다.
     */
    public static final class Request {

        private final String method;
        private final StringBuilder address;
        private final String host;
        private final HttpRequest.Builder builder = HttpRequest.newBuilder();
        private final List<Part> parts = new ArrayList<>();
        private BodyPublisher body;
        private String bodyType;
        private boolean contentTypeSet;
        private Duration timeout = DEFAULT_TIMEOUT;
        private int maxResponseBytes = DEFAULT_MAX_RESPONSE_BYTES;

        private Request(String method, String url) {
            this.method = Objects.requireNonNull(method, "method").toUpperCase(Locale.ROOT);
            this.address = new StringBuilder(encodeUrl(Objects.requireNonNull(url, "url")));
            this.host = toUri(address.toString()).getHost();
            builder.method(this.method, BodyPublishers.noBody());
        }

        /**
         * Adds a query parameter to the URL. A null value is left out.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 주소에 쿼리 파라미터를 붙입니다(메서드와 상관없음). 값이 null 이면 넣지 않습니다.
         *
         * @param name  이름
         * @param value 값(문자열로 바꿔 인코딩)
         * @return 이 요청
         */
        public Request query(String name, Object value) {
            if (value != null) {
                var last = address.charAt(address.length() - 1);
                address.append(address.indexOf("?") < 0 ? "?" : last == '?' || last == '&' ? "" : "&");
                address.append(encode(name)).append('=').append(encode(String.valueOf(value)));
            }
            return this;
        }

        /**
         * Sets a request header, replacing an earlier value of the same name. The JDK does not allow some names
         * ({@code Host}, {@code Content-Length}, {@code Connection} ...).
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 요청 헤더를 넣습니다. 같은 이름은 바꿉니다. JDK 가 직접 정하는 이름({@code Host}·{@code Content-Length}·{@code Connection} 등)은 넣을 수 없습니다.
         *
         * @param name  이름
         * @param value 값
         * @return 이 요청
         * @throws IllegalArgumentException 넣을 수 없는 이름이거나 값에 줄바꿈 등이 있음(메시지에 값은 넣지 않음)
         */
        public Request header(String name, String value) {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
            try {
                builder.setHeader(name, value);
            } catch (IllegalArgumentException e) {
                // JDK 메시지에는 헤더 값(API 키 등)이 들어 있어 원인으로도 붙이지 않는다
                throw new IllegalArgumentException("Restricted header name or invalid header value: " + name);
            }
            contentTypeSet |= "Content-Type".equalsIgnoreCase(name);
            return this;
        }

        /**
         * Sets {@code Authorization: Bearer <token>}.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * {@code Authorization: Bearer <토큰>} 헤더를 넣습니다.
         *
         * @param token 토큰·API 키
         * @return 이 요청
         */
        public Request bearer(String token) {
            return header("Authorization", "Bearer " + Objects.requireNonNull(token, "token"));
        }

        /**
         * Adds a form field. The body is {@code application/x-www-form-urlencoded}, or {@code multipart/form-data} once a
         * file is added. A null value is left out.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 폼 값을 더합니다. 본문은 {@code application/x-www-form-urlencoded} 이고, 파일을 하나라도 더하면 {@code multipart/form-data} 가 됩니다.
         * 값이 null 이면 넣지 않습니다.
         *
         * @param name  이름(같은 이름을 여러 번 쓸 수 있음)
         * @param value 값
         * @return 이 요청
         */
        public Request form(String name, Object value) {
            Objects.requireNonNull(name, "name");
            if (value != null) {
                parts.add(new Part(name, String.valueOf(value), null, null, null));
            }
            return this;
        }

        /**
         * Adds a file held in memory ({@code multipart/form-data}).
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 메모리에 있는 파일을 더합니다({@code multipart/form-data}).
         *
         * @param name     이름(같은 이름을 여러 번 쓸 수 있음)
         * @param filename 확장자를 포함한 파일 이름
         * @param content  내용
         * @return 이 요청
         */
        public Request file(String name, String filename, byte[] content) {
            parts.add(new Part(Objects.requireNonNull(name, "name"), null, Objects.requireNonNull(filename, "filename"),
                    Objects.requireNonNull(content, "content"), null));
            return this;
        }

        /**
         * Adds a file on disk ({@code multipart/form-data}). It is streamed, not read into memory.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 디스크의 파일을 더합니다({@code multipart/form-data}). 메모리에 다 읽지 않고 흘려보내므로 큰 파일에도 씁니다.
         *
         * @param name 이름(같은 이름을 여러 번 쓸 수 있음)
         * @param file 파일(이름은 파일 이름 그대로)
         * @return 이 요청
         */
        public Request file(String name, Path file) {
            parts.add(new Part(Objects.requireNonNull(name, "name"), null, String.valueOf(file.getFileName()), null, file));
            return this;
        }

        /**
         * Sends a JSON body. A string is sent as it is (JSON text made elsewhere); anything else is serialized with
         * {@link S2JsonUtil}.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * JSON 본문을 넣습니다. 문자열은 이미 만든 JSON 으로 보고 그대로 보내고, 그 밖의 값은 {@link S2JsonUtil} 로 바꿔 보냅니다.
         *
         * @param value JSON 문자열, 또는 Map·List·DTO 등
         * @return 이 요청
         */
        public Request json(Object value) {
            var json = value instanceof String text ? text : S2JsonUtil.toJson(value);
            return body(json.getBytes(StandardCharsets.UTF_8), "application/json");
        }

        /**
         * Sends raw bytes as the body.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 바이트를 본문으로 그대로 보냅니다.
         *
         * @param content     내용
         * @param contentType {@code Content-Type}({@link #header} 로 따로 넣었으면 그 값이 우선)
         * @return 이 요청
         */
        public Request body(byte[] content, String contentType) {
            this.body = BodyPublishers.ofByteArray(content);
            this.bodyType = Objects.requireNonNull(contentType, "contentType");
            return this;
        }

        /**
         * Limits the whole call, from connecting to the last byte of the body (default 30 seconds).
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 연결부터 본문을 다 받을 때까지 전체 시간을 제한합니다(기본 30초).
         *
         * @param timeout 0 보다 큰 시간
         * @return 이 요청
         */
        public Request timeout(Duration timeout) {
            if (timeout.isZero() || timeout.isNegative()) {
                throw new IllegalArgumentException("Timeout must be positive: " + timeout);
            }
            this.timeout = timeout;
            return this;
        }

        /**
         * Limits the size of the response body (default 10 MB). A larger one is cut off with an {@link IOException}.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 응답 본문 크기를 제한합니다(기본 10MB). 넘으면 받기를 멈추고 {@link IOException} 을 던집니다.
         *
         * @param maxResponseBytes 최대 바이트 수(0 이상)
         * @return 이 요청
         */
        public Request maxResponseBytes(int maxResponseBytes) {
            if (maxResponseBytes < 0) {
                throw new IllegalArgumentException("Response size limit must not be negative: " + maxResponseBytes);
            }
            this.maxResponseBytes = maxResponseBytes;
            return this;
        }

        /**
         * Sends the request and waits for the answer.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 요청을 보내고 응답을 기다립니다. 4xx·5xx 도 예외 없이 돌려주므로 {@link Response#isSuccess()} 나 {@link Response#status()} 를 확인합니다.
         *
         * @return 응답
         * @throws HttpTimeoutException  시간 안에 응답을 다 받지 못함
         * @throws IOException           연결 실패, 응답이 크기 제한을 넘음, 보낼 파일을 읽지 못함, 기다리는 중 스레드가 중단됨(중단 표시는 남겨 둠)
         * @throws IllegalStateException 폼·파일과 {@link #json}·{@link #body} 를 함께 넣음
         */
        public Response send() throws IOException {
            var request = build();
            var limit = maxResponseBytes;
            var started = System.nanoTime();
            // HttpRequest.timeout 은 JDK 에 따라 응답 헤더까지만 재므로, 본문까지 걸리도록 직접 기다린다
            var future = ClientHolder.get().sendAsync(request, info -> new LimitedBody(limit, info.headers().firstValueAsLong("Content-Length").orElse(0)));
            HttpResponse<LimitedBody> response;
            try {
                response = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                future.cancel(true);
                throw new HttpTimeoutException("No complete response from " + host + " within " + timeout.toMillis() + " ms");
            } catch (InterruptedException e) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Interrupted while waiting for " + host);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof IOException cause) {
                    throw cause;
                }
                throw new IOException("Request to " + host + " failed", e.getCause());
            }
            if (logger.isDebugEnabled()) {
                logger.debug("REST call: {} {} -> {} ({} ms)", method, host, response.statusCode(),
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
            }
            return new Response(response.statusCode(), response.headers(), response.body().take());
        }

        private HttpRequest build() throws IOException {
            var uri = toUri(address.toString());
            builder.uri(uri);
            if ("http".equalsIgnoreCase(uri.getScheme())) {
                // 평문 HTTP 에서 HTTP/2 로 올리는 헤더(Upgrade: h2c)를 보내면 요청을 거절하는 옛 서버가 있다
                builder.version(HttpClient.Version.HTTP_1_1);
            }
            if (!parts.isEmpty()) {
                if (body != null) {
                    throw new IllegalStateException("A request has either form fields and files or a json/raw body, not both");
                }
                if (parts.stream().anyMatch(Part::isFile)) {
                    var boundary = "s2-" + UUID.randomUUID();
                    // 구분자를 알려 줘야 하므로 따로 넣은 Content-Type 보다 우선한다
                    builder.setHeader("Content-Type", "multipart/form-data; boundary=" + boundary);
                    return builder.method(method, multipart(boundary)).build();
                }
                contentType("application/x-www-form-urlencoded");
                return builder.method(method, BodyPublishers.ofString(urlEncoded())).build();
            }
            if (body != null) {
                contentType(bodyType);
                builder.method(method, body);
            }
            return builder.build();
        }

        private void contentType(String type) {
            if (!contentTypeSet) {
                builder.setHeader("Content-Type", type);
            }
        }

        private String urlEncoded() {
            var form = new StringBuilder();
            for (var part : parts) {
                form.append(form.isEmpty() ? "" : "&").append(encode(part.name())).append('=').append(encode(part.value()));
            }
            return form.toString();
        }

        private BodyPublisher multipart(String boundary) throws IOException {
            var publishers = new ArrayList<BodyPublisher>();
            for (var part : parts) {
                var head = new StringBuilder("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"")
                        .append(quoted(part.name())).append('"');
                if (part.isFile()) {
                    var type = URLConnection.guessContentTypeFromName(part.filename());
                    head.append("; filename=\"").append(quoted(part.filename())).append("\"\r\nContent-Type: ")
                            .append(type == null ? "application/octet-stream" : type);
                }
                publishers.add(BodyPublishers.ofString(head.append("\r\n\r\n").toString()));
                if (part.path() != null) {
                    publishers.add(BodyPublishers.ofFile(part.path()));
                } else {
                    publishers.add(BodyPublishers.ofByteArray(
                            part.isFile() ? part.bytes() : part.value().getBytes(StandardCharsets.UTF_8)));
                }
                publishers.add(BodyPublishers.ofString("\r\n"));
            }
            publishers.add(BodyPublishers.ofString("--" + boundary + "--\r\n"));
            return BodyPublishers.concat(publishers.toArray(BodyPublisher[]::new));
        }

        /** 이름에 든 따옴표·줄바꿈이 헤더를 끊지 않게 한다(브라우저와 같은 방식) */
        private static String quoted(String name) {
            return name.replace("\"", "%22").replace("\r", "%0D").replace("\n", "%0A");
        }
    }

    /**
     * An answer from the server, whatever its status.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 서버의 응답(상태 코드와 상관없이). {@link #toString()} 은 상태 코드와 크기만 보여 주므로 로그에 써도 내용이 남지 않습니다.
     */
    public static final class Response {

        private final int status;
        private final HttpHeaders headers;
        private final byte[] body;

        private Response(int status, HttpHeaders headers, byte[] body) {
            this.status = status;
            this.headers = headers;
            this.body = body;
        }

        /**
         * The HTTP status code.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * HTTP 상태 코드.
         *
         * @return 상태 코드
         */
        public int status() {
            return status;
        }

        /**
         * Whether the status is 2xx.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 성공(2xx)인지 봅니다.
         *
         * @return 2xx 면 true
         */
        public boolean isSuccess() {
            return status >= 200 && status < 300;
        }

        /**
         * The first value of a response header, or null.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 응답 헤더의 첫 값. 없으면 null.
         *
         * @param name 이름(대소문자 구분 없음)
         * @return 값 또는 null
         */
        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }

        /**
         * All response headers.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 응답 헤더 전체(같은 이름이 여러 번 온 값까지).
         *
         * @return 헤더
         */
        public HttpHeaders headers() {
            return headers;
        }

        /**
         * The body as it was received; empty when there was none.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 받은 그대로의 본문. 없으면 빈 배열.
         *
         * @return 본문의 복사본
         */
        public byte[] bytes() {
            return body.clone();
        }

        /**
         * The body as text in the charset of {@code Content-Type} (UTF-8 when absent or unknown), otherwise unchanged.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 본문을 {@code Content-Type} 의 문자 집합으로 읽은 글자(없거나 모르는 이름이면 UTF-8). 유니코드 이스케이프 등은 풀지 않으므로 JSON 이 깨지지 않습니다.
         *
         * @return 본문. 없으면 빈 문자열
         */
        public String text() {
            return new String(body, charset(header("Content-Type")));
        }

        private static Charset charset(String contentType) {
            if (contentType != null) {
                for (var parameter : contentType.split(";")) {
                    var trimmed = parameter.strip();
                    if (trimmed.regionMatches(true, 0, "charset=", 0, 8)) {
                        try {
                            return Charset.forName(trimmed.substring(8).replace("\"", "").strip());
                        } catch (IllegalArgumentException e) {
                            return StandardCharsets.UTF_8;
                        }
                    }
                }
            }
            return StandardCharsets.UTF_8;
        }

        @Override
        public String toString() {
            return "HTTP " + status + " (" + body.length + " bytes)";
        }
    }

    /** 상한까지만 받는 UTF-8 본문. 넘으면 IOException 으로 실패한다 */
    static HttpResponse.BodySubscriber<String> limitedText(int limit) {
        return HttpResponse.BodySubscribers.mapping(new LimitedBody(limit, 0), body -> new String(body.take(), StandardCharsets.UTF_8));
    }

    /**
     * 본문을 메모리에 모으다가 정한 크기를 넘으면 받기를 멈춘다. 재사용하려고 열어 둔 연결이 이 객체와 결과를 붙들고 있으므로,
     * 결과로 본문 대신 이 객체를 넘기고 본문은 {@link #take} 로 꺼내며 비운다.
     */
    private static final class LimitedBody implements HttpResponse.BodySubscriber<LimitedBody> {

        private final int limit;
        private final int expected;
        /** 첫 조각이 올 때 만든다 — HEAD 응답은 Content-Length 만 있고 본문이 없다 */
        private byte[] received = new byte[0];
        private int size;
        private final CompletableFuture<LimitedBody> result = new CompletableFuture<>();
        private Flow.Subscription subscription;

        private LimitedBody(int limit, long contentLength) {
            this.limit = limit;
            this.expected = (int) Math.max(0, Math.min(limit, contentLength));
        }

        @Override
        public CompletionStage<LimitedBody> getBody() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) {
                if (result.isDone()) {
                    return;
                }
                var length = buffer.remaining();
                if (length > limit - size) {
                    subscription.cancel();
                    received = null;
                    result.completeExceptionally(new IOException("Response body exceeds the limit of " + limit + " bytes"));
                    return;
                }
                if (length > received.length - size) {
                    // 길이를 알면 한 번에 그만큼, 모르면 두 배씩 늘린다
                    var doubled = (int) Math.min(limit, received.length * 2L);
                    received = Arrays.copyOf(received, Math.max(size + length, Math.max(expected, doubled)));
                }
                buffer.get(received, size, length);
                size += length;
            }
        }

        @Override
        public void onError(Throwable throwable) {
            received = null;
            result.completeExceptionally(throwable);
        }

        @Override
        public void onComplete() {
            result.complete(this);
        }

        /** 받은 본문을 꺼내고 비운다(한 번만 부른다) */
        private byte[] take() {
            var body = received;
            received = null;
            return body.length == size ? body : Arrays.copyOf(body, size);
        }
    }
}
