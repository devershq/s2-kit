/*
 * S2 Kit Library
 *
 * Copyright 2020 - 2027 devers2 (이승수, Daejeon, Korea)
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

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Web Push cryptography with the JDK only (no third-party library):
 * <ul>
 * <li>payload encryption — RFC 8291 (Message Encryption for Web Push) with RFC 8188 {@code aes128gcm}, one record</li>
 * <li>sender identification — RFC 8292 VAPID, an ES256 JWT ({@code Authorization: vapid t=…, k=…})</li>
 * </ul>
 * Keys are raw base64url values: the public key is the uncompressed P-256 point (65 bytes), the private key the 32-byte
 * scalar — the same format as {@code applicationServerKey} in the browser and the subscription's {@code keys}.
 * Sending over HTTP is {@link S2WebPushSender}; the page side is {@code /s2-kit/js/s2.push.js} and the service worker
 * side {@code /s2-kit/js/s2.push.sw.js}.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * JDK 만으로(외부 라이브러리 없이) 구현한 웹 푸시 암호입니다.
 * <ul>
 * <li>내용 암호화 — RFC 8291(Message Encryption for Web Push) + RFC 8188 {@code aes128gcm}, 레코드 하나</li>
 * <li>보내는 서버 확인 — RFC 8292 VAPID, ES256 JWT({@code Authorization: vapid t=…, k=…})</li>
 * </ul>
 * 키는 모두 base64url 원시 값입니다 — 공개 키는 압축하지 않은 P-256 점 65바이트, 개인 키는 32바이트 스칼라(브라우저의
 * {@code applicationServerKey}·구독의 {@code keys} 와 같은 형식). HTTP 로 보내기는 {@link S2WebPushSender}, 화면 쪽은
 * {@code /s2-kit/js/s2.push.js}, 서비스 워커 쪽은 {@code /s2-kit/js/s2.push.sw.js} 입니다.
 *
 * <pre>{@code
 * String[] keys = S2WebPush.generateKeys();   // 한 번 만들어 설정에 둔다 [공개 키, 개인 키]
 * byte[] body = S2WebPush.encrypt(json.getBytes(UTF_8), subscription.p256dh(), subscription.auth());
 * }</pre>
 *
 * @author devers2
 * @since 2026
 */
public final class S2WebPush {

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();
    private static final ECParameterSpec P256 = p256();
    private static final SecureRandom RANDOM = new SecureRandom();
    /** 레코드 크기 — 내용(4KB 이하)이 레코드 하나에 들어가면 된다 */
    private static final int RECORD_SIZE = 4096;
    /** 레코드 하나에 넣을 수 있는 내용 최대 크기(RFC 8291 4장 — 머리 86, 구분 1, 인증 태그 16) */
    public static final int MAX_PAYLOAD = RECORD_SIZE - 16 - 1 - 86;

    private S2WebPush() {
    }

    /**
     * Creates a new VAPID key pair. Keep it: changing it makes existing subscriptions unusable.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 새 VAPID 키 쌍을 만듭니다. 한 번 정하면 바꾸지 않습니다(바꾸면 기존 구독으로 보낼 수 없어 사용자가 다시 켜야 함).
     *
     * @return [공개 키, 개인 키] base64url
     */
    public static String[] generateKeys() {
        KeyPair pair = newKeyPair();
        return new String[] { B64.encodeToString(rawPublicKey((ECPublicKey) pair.getPublic())),
                B64.encodeToString(rawPrivateKey((ECPrivateKey) pair.getPrivate())) };
    }

    /**
     * Encrypts a payload for one subscription (RFC 8291 3.4, RFC 8188 2.1).
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 받는 브라우저의 키로 내용을 암호화합니다(RFC 8291 3.4·RFC 8188 2.1).
     *
     * @param plaintext 내용(JSON 등, {@link #MAX_PAYLOAD} 바이트 이하)
     * @param p256dh    받는 쪽 공개 키(구독의 {@code keys.p256dh})
     * @param auth      받는 쪽 인증 비밀(구독의 {@code keys.auth}, 16바이트)
     * @return 요청 본문({@code Content-Encoding: aes128gcm})
     * @throws IllegalArgumentException 내용이 너무 크거나 키 형식이 틀림
     */
    public static byte[] encrypt(byte[] plaintext, String p256dh, String auth) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return encrypt(plaintext, B64D.decode(p256dh), B64D.decode(auth), newKeyPair(), salt);
    }

    /** 시험용 — 보내는 쪽 임시 키와 salt 를 정해 넣는다(RFC 8291 부록 A 값으로 확인) */
    static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] authSecret, KeyPair asKeys, byte[] salt) {
        if (plaintext.length > MAX_PAYLOAD) {
            throw new IllegalArgumentException("Web push payload too large: " + plaintext.length + " bytes");
        }
        try {
            byte[] asPublic = rawPublicKey((ECPublicKey) asKeys.getPublic());
            byte[] ecdhSecret = agree(asKeys, uaPublic);
            byte[][] keys = contentKeys(authSecret, ecdhSecret, uaPublic, asPublic, salt);

            // 마지막(하나뿐인) 레코드: 내용 || 0x02 (덧붙임 없음)
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keys[0], "AES"), new GCMParameterSpec(128, keys[1]));
            byte[] record = cipher.doFinal(concat(plaintext, new byte[] { 2 }));

            // 머리: salt(16) || rs(4) || idlen(1) || keyid(보내는 쪽 공개 키 65)
            ByteBuffer header = ByteBuffer.allocate(16 + 4 + 1 + asPublic.length);
            header.put(salt).putInt(RECORD_SIZE).put((byte) asPublic.length).put(asPublic);
            return concat(header.array(), record);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Web push encryption failed", e);
        }
    }

    /**
     * Decrypts a message as the browser does — for tests that play the receiving side.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 브라우저가 하는 풀기 — 받는 쪽을 흉내 내는 시험용입니다.
     *
     * @param body     {@link #encrypt} 결과
     * @param receiver 받는 쪽 키 쌍({@link #newKeyPair()} 으로 만들고 공개 키는 {@link #rawPublicKey} 로 구독 값에 씀)
     * @param auth     받는 쪽 인증 비밀(16바이트)
     * @return 내용
     * @throws GeneralSecurityException 키가 맞지 않거나 내용이 바뀜
     */
    public static byte[] decrypt(byte[] body, KeyPair receiver, byte[] auth) throws GeneralSecurityException {
        byte[] salt = Arrays.copyOfRange(body, 0, 16);
        int idlen = body[20];
        byte[] asPublic = Arrays.copyOfRange(body, 21, 21 + idlen);
        byte[] uaPublic = rawPublicKey((ECPublicKey) receiver.getPublic());
        byte[][] keys = contentKeys(auth, agree(receiver, asPublic), uaPublic, asPublic, salt);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keys[0], "AES"), new GCMParameterSpec(128, keys[1]));
        byte[] padded = cipher.doFinal(Arrays.copyOfRange(body, 21 + idlen, body.length));
        if (padded.length == 0 || padded[padded.length - 1] != 2) {
            throw new GeneralSecurityException("Not a single last record");
        }
        return Arrays.copyOf(padded, padded.length - 1);
    }

    /**
     * The VAPID {@code Authorization} header value.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * VAPID {@code Authorization} 헤더 값을 만듭니다.
     *
     * @param audience   푸시 서비스 출처(구독 주소의 {@code scheme://host})
     * @param subject    연락처({@code mailto:…} 또는 {@code https://…})
     * @param expiresAt  만료 시각(epoch 초, 지금부터 24시간 이내)
     * @param publicKey  VAPID 공개 키
     * @param privateKey VAPID 개인 키
     * @return {@code vapid t=…, k=…}
     */
    public static String vapidAuthorization(String audience, String subject, long expiresAt, String publicKey, String privateKey) {
        String header = B64.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        String claims = B64.encodeToString(("{\"aud\":\"" + json(audience) + "\",\"exp\":" + expiresAt + ",\"sub\":\""
                + json(subject) + "\"}").getBytes(StandardCharsets.UTF_8));
        String unsigned = header + "." + claims;
        try {
            Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
            signer.initSign(privateKey(B64D.decode(privateKey)));
            signer.update(unsigned.getBytes(StandardCharsets.US_ASCII));
            return "vapid t=" + unsigned + "." + B64.encodeToString(signer.sign()) + ", k=" + publicKey;
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("VAPID signing failed", e);
        }
    }

    /**
     * Whether the two keys are one pair (for checking settings at startup).
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 공개 키와 개인 키가 한 쌍인지 확인합니다(시작할 때 설정 확인용).
     *
     * @param publicKey  공개 키
     * @param privateKey 개인 키
     * @return 한 쌍이면 true(형식이 틀리면 false)
     */
    public static boolean isPair(String publicKey, String privateKey) {
        try {
            byte[] probe = "s2-web-push".getBytes(StandardCharsets.US_ASCII);
            Signature signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign(privateKey(B64D.decode(privateKey)));
            signer.update(probe);
            byte[] signature = signer.sign();
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(publicKey(B64D.decode(publicKey)));
            verifier.update(probe);
            return verifier.verify(signature);
        } catch (GeneralSecurityException | IllegalArgumentException | NullPointerException e) {
            return false;
        }
    }

    // ── 키 ──

    /**
     * A new P-256 key pair (for example a fake browser in tests).
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 새 P-256 키 쌍(시험에서 가짜 브라우저 키 등).
     *
     * @return 키 쌍
     */
    public static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The raw uncompressed point (65 bytes) of a P-256 public key.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * P-256 공개 키의 압축하지 않은 점(65바이트) — base64url 로 바꾸면 구독의 {@code p256dh} 형식.
     *
     * @param key 공개 키
     * @return 65바이트
     */
    public static byte[] rawPublicKey(ECPublicKey key) {
        return concat(new byte[] { 4 }, fixed32(key.getW().getAffineX()), fixed32(key.getW().getAffineY()));
    }

    static byte[] rawPrivateKey(ECPrivateKey key) {
        return fixed32(key.getS());
    }

    static KeyPair keyPair(byte[] rawPublic, byte[] rawPrivate) throws GeneralSecurityException {
        return new KeyPair(publicKey(rawPublic), privateKey(rawPrivate));
    }

    static ECPublicKey publicKey(byte[] raw) throws GeneralSecurityException {
        if (raw.length != 65 || raw[0] != 4) {
            throw new GeneralSecurityException("Not an uncompressed P-256 point");
        }
        ECPoint point = new ECPoint(new BigInteger(1, Arrays.copyOfRange(raw, 1, 33)), new BigInteger(1, Arrays.copyOfRange(raw, 33, 65)));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, P256));
    }

    static ECPrivateKey privateKey(byte[] raw) throws GeneralSecurityException {
        return (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(new BigInteger(1, raw), P256));
    }

    private static byte[] fixed32(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length == 32) {
            return bytes;
        }
        byte[] out = new byte[32];
        int copy = Math.min(bytes.length, 32);
        System.arraycopy(bytes, bytes.length - copy, out, 32 - copy, copy);
        return out;
    }

    private static ECParameterSpec p256() {
        try {
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            return parameters.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    // ── 키 합의·내용 키(RFC 8291 3.3·3.4) ──

    private static byte[] agree(KeyPair own, byte[] otherPublic) throws GeneralSecurityException {
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(own.getPrivate());
        agreement.doPhase(publicKey(otherPublic), true);
        return agreement.generateSecret();
    }

    /** [내용 키 16, nonce 12] */
    private static byte[][] contentKeys(byte[] authSecret, byte[] ecdhSecret, byte[] uaPublic, byte[] asPublic, byte[] salt)
            throws GeneralSecurityException {
        // IKM = HKDF(auth_secret, ecdh_secret, "WebPush: info" || 0x00 || ua_public || as_public, 32)
        byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), uaPublic, asPublic);
        byte[] ikm = hkdf(authSecret, ecdhSecret, keyInfo, 32);
        return new byte[][] { hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16),
                hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12) };
    }

    // ── HKDF(RFC 5869, SHA-256) — 출력은 32바이트 이하만 쓰므로 한 블록 ──

    private static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws GeneralSecurityException {
        byte[] prk = hmac(salt, ikm);
        return Arrays.copyOf(hmac(prk, concat(info, new byte[] { 1 })), length);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    private static String json(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
