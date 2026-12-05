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

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import io.nayuki.qrcodegen.QrCode;

/**
 * TOTP (RFC 6238) one-time codes for two-factor authentication with authenticator apps (Google Authenticator, Microsoft Authenticator, etc.).
 * Uses the defaults every app supports: HMAC-SHA1, 30-second steps, 6 digits.
 * <ul>
 * <li>{@link #newSecret()} creates a Base32 secret; register it in the app with {@link #uri} (shown as a QR code by {@link #qrSvg}).</li>
 * <li>{@link #verify} accepts one step before and after the current one to absorb clock drift and returns the matched step,
 * so the caller can store it and reject the same code again (replay protection).</li>
 * <li>Store the secret encrypted (for example with {@link S2EncryptionUtil}); anyone holding it can generate codes.</li>
 * </ul>
 *
 * <p><b>[한국어 설명]</b></p>
 * 인증 앱(구글 OTP, Microsoft Authenticator 등)으로 하는 2단계 인증용 TOTP(RFC 6238) 코드. 모든 앱이 지원하는 기본값(HMAC-SHA1, 30초, 6자리)을 쓴다.
 * <ul>
 * <li>{@link #newSecret()} 로 Base32 비밀값을 만들고, {@link #uri} 주소를 앱에 등록한다({@link #qrSvg} 로 QR 그림).</li>
 * <li>{@link #verify} 는 기기 시계 차이를 감안해 앞뒤 한 칸까지 받고 맞은 시간 칸을 돌려준다 — 호출하는 쪽이 그 칸을 저장해 같은 코드를 다시 받지 않게 한다(재사용 방지).</li>
 * <li>비밀값은 암호화해 저장한다(예: {@link S2EncryptionUtil}) — 비밀값이 있으면 누구나 코드를 만들 수 있다.</li>
 * </ul>
 *
 * @author devers2
 * @since 2.2.1
 */
public final class S2Totp {

    /** Seconds per step | 한 시간 칸의 길이(초) */
    public static final int STEP_SECONDS = 30;
    /** Code length | 코드 자릿수 */
    public static final int DIGITS = 6;

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();

    private S2Totp() {
    }

    /**
     * Creates a new 160-bit secret encoded in Base32 (32 characters).
     *
     * <p><b>[한국어 설명]</b></p>
     * 새 비밀값(160비트, Base32 32자)을 만든다.
     *
     * @return Base32 secret | Base32 비밀값
     */
    public static String newSecret() {
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        return base32(bytes);
    }

    /**
     * Returns the time step for the given time.
     *
     * <p><b>[한국어 설명]</b></p>
     * 그 시각의 시간 칸을 돌려준다.
     *
     * @param epochSeconds Unix time in seconds | 유닉스 시각(초)
     * @return time step | 시간 칸
     */
    public static long step(long epochSeconds) {
        return Math.floorDiv(epochSeconds, STEP_SECONDS);
    }

    /**
     * Returns the 6-digit code of a time step.
     *
     * <p><b>[한국어 설명]</b></p>
     * 그 시간 칸의 6자리 코드를 돌려준다.
     *
     * @param secret Base32 secret | Base32 비밀값
     * @param step   time step | 시간 칸
     * @return zero-padded code | 앞을 0 으로 채운 코드
     * @throws IllegalArgumentException if the secret is not Base32 | 비밀값이 Base32 가 아닐 때
     */
    public static String code(String secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(unbase32(secret), "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24) | ((hash[offset + 1] & 0xff) << 16) | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            return String.format(Locale.ROOT, "%06d", binary % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOTP calculation failed: " + e.getMessage(), e);
        }
    }

    /**
     * Verifies a code, accepting one step before and after the current one (±30 seconds). Spaces in the code are ignored.
     *
     * <p><b>[한국어 설명]</b></p>
     * 코드를 확인한다. 기기 시계 차이를 감안해 앞뒤 한 칸(±30초)까지 받고, 코드 안의 공백은 무시한다.
     *
     * @param secret       Base32 secret (null fails) | Base32 비밀값(null 이면 실패)
     * @param code         code typed by the user | 사용자가 넣은 코드
     * @param epochSeconds current Unix time in seconds | 지금 유닉스 시각(초)
     * @return matched step, or -1 if it does not match | 맞은 시간 칸, 틀리면 -1
     */
    public static long verify(String secret, String code, long epochSeconds) {
        if (secret == null || code == null) {
            return -1;
        }
        String digits = code.replaceAll("\\s", "");
        if (!digits.matches("\\d{" + DIGITS + "}")) {
            return -1;
        }
        long now = step(epochSeconds);
        byte[] typed = digits.getBytes(StandardCharsets.US_ASCII);
        for (long s = now - 1; s <= now + 1; s++) {
            // 시간 차이로 코드를 짐작하지 못하게 고정 시간 비교
            if (MessageDigest.isEqual(code(secret, s).getBytes(StandardCharsets.US_ASCII), typed)) {
                return s;
            }
        }
        return -1;
    }

    /**
     * Returns the {@code otpauth://} URI that authenticator apps register (the QR code content).
     *
     * <p><b>[한국어 설명]</b></p>
     * 인증 앱이 등록하는 {@code otpauth://} 주소(QR 내용)를 돌려준다.
     *
     * @param issuer  service name shown in the app | 앱에 보일 서비스 이름
     * @param account account name shown in the app | 앱에 보일 계정 이름
     * @param secret  Base32 secret | Base32 비밀값
     * @return otpauth URI | otpauth 주소
     */
    public static String uri(String issuer, String account, String secret) {
        return "otpauth://totp/" + encode(issuer) + ":" + encode(account) + "?secret=" + secret + "&issuer=" + encode(issuer)
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + STEP_SECONDS;
    }

    /**
     * Renders text (such as {@link #uri}) as a QR code SVG on the server, so the secret is never sent to an external QR service.
     *
     * <p><b>[한국어 설명]</b></p>
     * 글자(예: {@link #uri})를 서버에서 QR 그림(SVG)으로 만든다 — 비밀값을 바깥 QR 서비스로 보내지 않게.
     *
     * @param text    QR content | QR 내용
     * @param sizePx  displayed width and height in pixels | 화면에 보일 가로·세로(픽셀)
     * @return SVG markup | SVG 문자열
     */
    public static String qrSvg(String text, int sizePx) {
        QrCode qr = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int border = 2;
        int size = qr.size + border * 2;
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (qr.getModule(x, y)) {
                    path.append('M').append(x + border).append(',').append(y + border).append("h1v1h-1z");
                }
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + size + " " + size + "\" width=\"" + sizePx + "\" height=\""
                + sizePx + "\" shape-rendering=\"crispEdges\" role=\"img\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path d=\""
                + path + "\" fill=\"#000\"/></svg>";
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static String base32(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32.charAt((buffer >> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) {
            out.append(BASE32.charAt((buffer << (5 - bits)) & 31));
        }
        return out.toString();
    }

    static byte[] unbase32(String text) {
        String clean = text.replace("=", "").replace(" ", "").toUpperCase(Locale.ROOT);
        ByteBuffer out = ByteBuffer.allocate(clean.length() * 5 / 8);
        int buffer = 0;
        int bits = 0;
        for (char c : clean.toCharArray()) {
            int v = BASE32.indexOf(c);
            if (v < 0) {
                throw new IllegalArgumentException("Secret is not Base32: invalid character '" + c + "'");
            }
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8) {
                out.put((byte) (buffer >> (bits - 8)));
                bits -= 8;
            }
        }
        return out.array();
    }
}
