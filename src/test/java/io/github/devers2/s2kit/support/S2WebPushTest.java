package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/** 웹 푸시 — RFC 8291 부록 A 의 값과 같은지, 받는 쪽으로 풀리는지, VAPID 서명, 보내기 결과(가짜 푸시 서비스) */
class S2WebPushTest {

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    // RFC 8291 Appendix A
    private static final String PLAINTEXT = "When I grow up, I want to be a watermelon";
    private static final String AS_PUBLIC = "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8";
    private static final String AS_PRIVATE = "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw";
    private static final String UA_PUBLIC = "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";
    private static final String UA_PRIVATE = "q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94";
    private static final String AUTH = "BTBZMqHH6r4Tts7J_aSIgg";
    private static final String SALT = "DGv6ra1nlYgDCS1FRnbzlw";
    private static final String MESSAGE = "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN";

    @Test
    void sameAsRfc8291AppendixA() throws Exception {
        KeyPair as = S2WebPush.keyPair(B64D.decode(AS_PUBLIC), B64D.decode(AS_PRIVATE));
        byte[] body = S2WebPush.encrypt(PLAINTEXT.getBytes(StandardCharsets.UTF_8), B64D.decode(UA_PUBLIC), B64D.decode(AUTH), as,
                B64D.decode(SALT));
        assertEquals(MESSAGE, B64.encodeToString(body));
        KeyPair ua = S2WebPush.keyPair(B64D.decode(UA_PUBLIC), B64D.decode(UA_PRIVATE));
        assertEquals(PLAINTEXT, new String(S2WebPush.decrypt(B64D.decode(MESSAGE), ua, B64D.decode(AUTH)), StandardCharsets.UTF_8));
    }

    @Test
    void receiverDecrypts() throws Exception {
        KeyPair ua = S2WebPush.newKeyPair();
        byte[] auth = new byte[16];
        Arrays.fill(auth, (byte) 7);
        String json = "{\"title\":\"판가름 났어요\",\"url\":\"/m/1\"}";
        byte[] body = S2WebPush.encrypt(json.getBytes(StandardCharsets.UTF_8), B64.encodeToString(S2WebPush.rawPublicKey((ECPublicKey) ua.getPublic())),
                B64.encodeToString(auth));
        assertEquals(json, new String(S2WebPush.decrypt(body, ua, auth), StandardCharsets.UTF_8));
        assertThrows(Exception.class, () -> S2WebPush.decrypt(body, S2WebPush.newKeyPair(), auth));
        assertThrows(IllegalArgumentException.class, () -> S2WebPush.encrypt(new byte[S2WebPush.MAX_PAYLOAD + 1],
                B64.encodeToString(S2WebPush.rawPublicKey((ECPublicKey) ua.getPublic())), B64.encodeToString(auth)));
    }

    @Test
    void vapidSignatureVerifiesWithPublicKey() throws Exception {
        String[] keys = S2WebPush.generateKeys();
        assertTrue(S2WebPush.isPair(keys[0], keys[1]));
        assertFalse(S2WebPush.isPair(keys[0], S2WebPush.generateKeys()[1]));
        assertFalse(S2WebPush.isPair("not-a-key", keys[1]));

        String header = S2WebPush.vapidAuthorization("https://fcm.googleapis.com", "mailto:a@example.com", 1_700_000_000L, keys[0], keys[1]);
        assertTrue(header.startsWith("vapid t=") && header.endsWith(", k=" + keys[0]));
        String[] parts = header.substring("vapid t=".length(), header.indexOf(", k=")).split("\\.");
        assertEquals("{\"aud\":\"https://fcm.googleapis.com\",\"exp\":1700000000,\"sub\":\"mailto:a@example.com\"}",
                new String(B64D.decode(parts[1]), StandardCharsets.UTF_8));
        Signature verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
        verifier.initVerify(S2WebPush.publicKey(B64D.decode(keys[0])));
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(verifier.verify(B64D.decode(parts[2])));
    }

    @Test
    void senderReportsPushServiceAnswers() throws Exception {
        List<Map<String, String>> headers = new CopyOnWriteArrayList<>();
        Map<String, byte[]> bodies = new ConcurrentHashMap<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            Map<String, String> h = new ConcurrentHashMap<>();
            exchange.getRequestHeaders().forEach((k, v) -> h.put(k.toLowerCase(), v.get(0)));
            headers.add(h);
            bodies.put(path, exchange.getRequestBody().readAllBytes());
            exchange.sendResponseHeaders(path.startsWith("/ok") ? 201 : path.startsWith("/gone") ? 410 : 500, -1);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            String[] keys = S2WebPush.generateKeys();
            S2WebPushSender sender = new S2WebPushSender(keys[0], keys[1], "mailto:a@example.com", java.time.Clock.systemUTC(),
                    java.net.http.HttpClient.newHttpClient());
            KeyPair ua = S2WebPush.newKeyPair();
            byte[] auth = new byte[16];
            String p256dh = B64.encodeToString(S2WebPush.rawPublicKey((ECPublicKey) ua.getPublic()));
            byte[] payload = "{\"title\":\"hi\"}".getBytes(StandardCharsets.UTF_8);

            assertEquals(S2WebPushSender.Result.SENT, sender.send(base + "/ok/1", p256dh, B64.encodeToString(auth), payload, Duration.ofHours(1)));
            assertEquals(S2WebPushSender.Result.GONE, sender.send(base + "/gone/1", p256dh, B64.encodeToString(auth), payload, Duration.ofHours(1)));
            assertEquals(S2WebPushSender.Result.FAILED, sender.send(base + "/fail/1", p256dh, B64.encodeToString(auth), payload, Duration.ofHours(1)));
            assertEquals(S2WebPushSender.Result.FAILED, sender.send(base + "/ok/2", "bad", B64.encodeToString(auth), payload, Duration.ofHours(1)));

            // 기본 생성자는 브라우저 푸시 서비스가 아닌 주소(구독으로 받은 내부망 주소 등)로는 보내지 않는다
            int before = headers.size();
            S2WebPushSender checked = new S2WebPushSender(keys[0], keys[1], "mailto:a@example.com");
            assertEquals(S2WebPushSender.Result.FAILED, checked.send(base + "/ok/3", p256dh, B64.encodeToString(auth), payload, Duration.ofHours(1)));
            assertEquals(before, headers.size());

            // 닫으면 보내지 않는다. 넘겨받은 HttpClient 는 그대로 쓸 수 있다
            checked.close();
            checked.close();
            var shared = java.net.http.HttpClient.newHttpClient();
            var borrowed = new S2WebPushSender(keys[0], keys[1], "mailto:a@example.com", java.time.Clock.systemUTC(), shared);
            borrowed.close();
            assertEquals(S2WebPushSender.Result.FAILED, borrowed.send(base + "/ok/4", p256dh, B64.encodeToString(auth), payload, Duration.ofHours(1)));
            assertEquals(before, headers.size());
            try (var again = new S2WebPushSender(keys[0], keys[1], "mailto:a@example.com", java.time.Clock.systemUTC(), shared)) {
                assertEquals(S2WebPushSender.Result.SENT, again.send(base + "/ok/5", p256dh, B64.encodeToString(auth), payload, Duration.ofHours(1)));
            }

            Map<String, String> first = headers.get(0);
            assertEquals("aes128gcm", first.get("content-encoding"));
            assertEquals("3600", first.get("ttl"));
            assertTrue(first.get("authorization").startsWith("vapid t=") && first.get("authorization").endsWith(", k=" + keys[0]));
            assertEquals("{\"title\":\"hi\"}", new String(S2WebPush.decrypt(bodies.get("/ok/1"), ua, auth), StandardCharsets.UTF_8));
            assertThrows(IllegalArgumentException.class, () -> new S2WebPushSender(keys[0], S2WebPush.generateKeys()[1], "mailto:a@example.com"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void onlyBrowserPushServicesAreKnown() {
        for (String endpoint : List.of("https://fcm.googleapis.com/fcm/send/abc:def", "https://android.googleapis.com/gcm/send/x",
                "https://updates.push.services.mozilla.com/wpush/v2/x", "https://web.push.apple.com/x", "https://WEB.push.apple.com:443/x",
                "https://wns2-par02p.notify.windows.com/w/?token=x")) {
            assertTrue(S2WebPushSender.isKnownPushService(endpoint), endpoint);
        }
        for (String endpoint : Arrays.asList(null, "", "not a url", "http://fcm.googleapis.com/x", "https://127.0.0.1/x", "https://evil.example/fcm.googleapis.com",
                "https://fcm.googleapis.com.evil.example/x", "https://evilfcm.googleapis.com/x", "https://fcm.googleapis.com@evil.example/x",
                "https://user@fcm.googleapis.com/x", "https://fcm.googleapis.com:8443/x", "file:///etc/passwd")) {
            assertFalse(S2WebPushSender.isKnownPushService(endpoint), String.valueOf(endpoint));
        }
    }
}
