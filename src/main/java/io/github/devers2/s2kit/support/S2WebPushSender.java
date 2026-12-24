/*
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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import io.github.devers2.s2util.log.S2LogManager;
import io.github.devers2.s2util.log.S2Logger;

/**
 * Sends Web Push messages: encrypts the payload ({@link S2WebPush}) and POSTs it to the browser's push service (FCM,
 * Mozilla, Apple) with a VAPID header (RFC 8030, 8291, 8292). It costs nothing and needs no account. Thread-safe —
 * make one with the server's key pair and share it; to send to many subscriptions at once, call {@link #send} from a
 * bounded executor.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 웹 푸시 보내기 — 내용을 암호화({@link S2WebPush})해 브라우저의 푸시 서비스(FCM·Mozilla·Apple)에 VAPID 헤더와 함께 POST 합니다
 * (RFC 8030·8291·8292). 비용·계정이 필요 없습니다. 여러 스레드가 함께 써도 되므로 서버 키 쌍으로 하나 만들어 나눠 쓰고,
 * 여러 구독에 한꺼번에 보낼 때는 동시 수를 제한한 실행기에서 {@link #send} 를 부릅니다.
 * <p>
 * 결과가 {@link Result#GONE}(404·410)이면 구독이 사라진 것이므로 저장한 구독을 지웁니다. {@link Result#FAILED} 는 잠시 뒤 다시 될 수 있습니다.
 * </p>
 *
 * <pre>{@code
 * S2WebPushSender sender = new S2WebPushSender(publicKey, privateKey, "mailto:admin@example.com");
 * String json = "{\"title\":\"판가름이 났어요\",\"body\":\"…\",\"url\":\"/m/1\"}";   // s2.push.sw.js 가 읽는 형식
 * S2WebPushSender.Result result = sender.send(endpoint, p256dh, auth, json.getBytes(UTF_8), Duration.ofHours(24));
 * }</pre>
 *
 * @author devers2
 * @since 2026
 */
public final class S2WebPushSender implements AutoCloseable {

    private static final S2Logger logger = S2LogManager.getLogger(S2WebPushSender.class);
    /** VAPID JWT 유효 시간(RFC 8292 — 24시간 이내) */
    private static final Duration JWT_LIFETIME = Duration.ofHours(12);
    /** 거절 응답 본문의 상한. 넘으면 읽기를 그만두고 실패로 본다 */
    private static final int MAX_RESPONSE_BYTES = 64 * 1024;

    /**
     * Outcome of one send.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 보낸 결과 — SENT 받음(2xx), GONE 구독이 사라짐(404·410 — 지운다), FAILED 그 밖의 거절·연결 실패.
     */
    public enum Result {
        SENT, GONE, FAILED
    }

    private final String publicKey;
    private final String privateKey;
    private final String subject;
    private final Clock clock;
    /** 닫으면 null */
    private volatile HttpClient http;
    /** 이 객체가 만든 클라이언트인지 — 받은 것은 닫지 않는다 */
    private final boolean ownsHttp;
    private final boolean knownServicesOnly;

    /** 브라우저 푸시 서비스의 주소: 크롬·삼성 인터넷 등(FCM), 파이어폭스, 엣지, 사파리 */
    private static final List<String> PUSH_SERVICE_HOSTS = List.of("fcm.googleapis.com", "android.googleapis.com",
            "push.services.mozilla.com", "notify.windows.com", "push.apple.com");

    /**
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 서버 VAPID 키 쌍과 연락처로 만듭니다. 알려진 브라우저 푸시 서비스({@link #isKnownPushService})로만 보냅니다 — 구독 주소는 화면이
     * 보내온 값이라, 그대로 믿으면 서버가 내부망 등 아무 주소로나 요청을 보내게 됩니다.
     *
     * @param publicKey  VAPID 공개 키(base64url — 화면의 {@code S2Push.subscribe} 에도 같은 값)
     * @param privateKey VAPID 개인 키(base64url)
     * @param subject    연락처({@code mailto:…} 또는 {@code https://…} — 푸시 서비스가 문제 있을 때 연락)
     * @throws IllegalArgumentException 두 키가 한 쌍이 아님
     */
    public S2WebPushSender(String publicKey, String privateKey, String subject) {
        this(publicKey, privateKey, subject, Clock.systemUTC(), HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(), true, true);
    }

    /**
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 시계·HTTP 클라이언트를 정해 만듭니다(시험, 프록시, 목록에 없는 푸시 서비스 등). 이렇게 만들면 구독 주소를 검사하지 않으므로,
     * 부르는 쪽이 {@link #isKnownPushService} 등으로 먼저 확인합니다.
     */
    public S2WebPushSender(String publicKey, String privateKey, String subject, Clock clock, HttpClient http) {
        this(publicKey, privateKey, subject, clock, http, false, false);
    }

    private S2WebPushSender(String publicKey, String privateKey, String subject, Clock clock, HttpClient http, boolean knownServicesOnly,
            boolean ownsHttp) {
        if (!S2WebPush.isPair(publicKey, privateKey)) {
            throw new IllegalArgumentException("Web push public and private keys are not a P-256 key pair");
        }
        this.publicKey = publicKey;
        this.privateKey = privateKey;
        this.subject = Objects.requireNonNull(subject, "subject");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.http = Objects.requireNonNull(http, "http");
        this.knownServicesOnly = knownServicesOnly;
        this.ownsHttp = ownsHttp;
    }

    /**
     * Lets go of the HTTP client this sender made so its thread and connections end; a client passed to the constructor is left
     * open. Call it when a web application stops but the JVM keeps running (WAR redeployment); a Spring bean is closed
     * automatically. Sending after this returns {@link Result#FAILED}.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 이 발송기가 만든 HTTP 클라이언트를 놓아 내부 스레드와 연결이 끝나게 합니다. 생성자로 받은 클라이언트는 닫지 않습니다. JVM 은 두고 웹
     * 앱만 멈출 때(WAR 재배포) 부르며, Spring 빈이면 저절로 불립니다. 닫은 뒤에 보내면 {@link Result#FAILED} 입니다.
     */
    @Override
    public void close() {
        var client = http;
        http = null;
        // JDK 21 부터 HttpClient 를 닫을 수 있다. 그 아래에서는 아무도 참조하지 않으면 내부 스레드가 끝난다
        if (ownsHttp && (Object) client instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception e) {
                logger.warn("Cannot close the web push HTTP client: {}", e.toString());
            }
        }
    }

    /**
     * Whether an endpoint belongs to a known browser push service (Google, Mozilla, Microsoft, Apple) over HTTPS. Check it
     * when a page registers a subscription, so the server never sends requests to an address someone made up.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 구독 주소가 알려진 브라우저 푸시 서비스(구글·모질라·마이크로소프트·애플)의 HTTPS 주소인지 봅니다. 화면이 보내온 구독을 저장할 때 확인하면,
     * 누가 지어낸 주소(내부망 등)로 서버가 요청을 보내지 않습니다.
     *
     * @param endpoint 구독 주소({@code subscription.endpoint}), null 허용
     * @return 알려진 푸시 서비스면 true
     */
    public static boolean isKnownPushService(String endpoint) {
        if (endpoint == null) {
            return false;
        }
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getPort() != -1 && uri.getPort() != 443) {
            return false;
        }
        var host = uri.getHost().toLowerCase(Locale.ROOT);
        return PUSH_SERVICE_HOSTS.stream().anyMatch(known -> host.equals(known) || host.endsWith("." + known));
    }

    /**
     * The public key pages subscribe with.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 화면이 구독할 때 쓰는 공개 키.
     *
     * @return VAPID 공개 키
     */
    public String publicKey() {
        return publicKey;
    }

    /**
     * Encrypts and sends one message to one subscription.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 구독 하나에 내용 하나를 암호화해 보냅니다. 예외를 던지지 않고 결과로 알려 줍니다(실패는 경고 로그).
     *
     * @param endpoint 구독 주소({@code subscription.endpoint})
     * @param p256dh   받는 쪽 공개 키({@code subscription.keys.p256dh})
     * @param auth     받는 쪽 인증 비밀({@code subscription.keys.auth})
     * @param payload  내용({@link S2WebPush#MAX_PAYLOAD} 바이트 이하 — 보통 UTF-8 JSON)
     * @param ttl      푸시 서비스가 꺼진 기기를 위해 보관하는 시간
     * @return 결과
     */
    public Result send(String endpoint, String p256dh, String auth, byte[] payload, Duration ttl) {
        if (knownServicesOnly && !isKnownPushService(endpoint)) {
            logger.warn("Web push refused: the endpoint is not a known browser push service");
            return Result.FAILED;
        }
        HttpClient client = http;
        if (client == null) {
            logger.warn("Web push refused: the sender is closed");
            return Result.FAILED;
        }
        try {
            URI uri = URI.create(endpoint);
            String audience = uri.getScheme() + "://" + uri.getRawAuthority();
            long expires = clock.instant().plus(JWT_LIFETIME).getEpochSecond();
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(15))
                    .header("TTL", String.valueOf(ttl.toSeconds()))
                    .header("Urgency", "normal")
                    .header("Content-Type", "application/octet-stream")
                    .header("Content-Encoding", "aes128gcm")
                    .header("Authorization", S2WebPush.vapidAuthorization(audience, subject, expires, publicKey, privateKey))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(S2WebPush.encrypt(payload, p256dh, auth)))
                    .build();
            HttpResponse<String> response = client.send(request, info -> {
                // 본문은 거절 사유를 로그에 남길 때만 쓰므로 그 밖에는 받지 않고 버린다
                var ignored = info.statusCode() / 100 == 2 || info.statusCode() == 404 || info.statusCode() == 410;
                return ignored ? HttpResponse.BodySubscribers.replacing("") : S2RestApiUtil.limitedText(MAX_RESPONSE_BYTES);
            });
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return Result.SENT;
            }
            if (status == 404 || status == 410) {
                return Result.GONE;
            }
            logger.warn("Web push rejected: {} status {} {}", uri.getHost(), status, response.body());
            return Result.FAILED;
        } catch (IOException | IllegalArgumentException e) {
            logger.warn("Web push failed: {}", e.toString());
            return Result.FAILED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.FAILED;
        }
    }
}
