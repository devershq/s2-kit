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

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class S2TotpTest {

    /** RFC 6238 부록 B 의 SHA1 비밀값("12345678901234567890")을 Base32 로 */
    private static final String RFC_SECRET = S2Totp.base32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test
    void RFC_6238_시험값의_뒤_6자리와_같다() {
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", RFC_SECRET);
        // 8자리 시험값 94287082·07081804·14050471·89005924·69279037 의 뒤 6자리
        assertEquals("287082", S2Totp.code(RFC_SECRET, S2Totp.step(59)));
        assertEquals("081804", S2Totp.code(RFC_SECRET, S2Totp.step(1111111109)));
        assertEquals("050471", S2Totp.code(RFC_SECRET, S2Totp.step(1111111111)));
        assertEquals("005924", S2Totp.code(RFC_SECRET, S2Totp.step(1234567890)));
        assertEquals("279037", S2Totp.code(RFC_SECRET, S2Totp.step(2000000000)));
    }

    @Test
    void 앞뒤_한_칸까지_받고_맞은_칸을_돌려준다() {
        long now = 1_700_000_000L;
        long step = S2Totp.step(now);
        assertEquals(step, S2Totp.verify(RFC_SECRET, S2Totp.code(RFC_SECRET, step), now));
        assertEquals(step - 1, S2Totp.verify(RFC_SECRET, S2Totp.code(RFC_SECRET, step - 1), now));
        assertEquals(step + 1, S2Totp.verify(RFC_SECRET, S2Totp.code(RFC_SECRET, step + 1), now));
        assertEquals(-1, S2Totp.verify(RFC_SECRET, S2Totp.code(RFC_SECRET, step - 2), now));
        // 공백은 무시, 형식이 틀리거나 비밀값이 없으면 실패
        String code = S2Totp.code(RFC_SECRET, step);
        assertEquals(step, S2Totp.verify(RFC_SECRET, code.substring(0, 3) + " " + code.substring(3), now));
        assertEquals(-1, S2Totp.verify(RFC_SECRET, "12345", now));
        assertEquals(-1, S2Totp.verify(RFC_SECRET, "abcdef", now));
        assertEquals(-1, S2Totp.verify(null, code, now));
        assertEquals(-1, S2Totp.verify(RFC_SECRET, null, now));
    }

    @Test
    void 새_비밀값은_Base32_32자이고_되돌리면_20바이트() {
        String secret = S2Totp.newSecret();
        assertTrue(secret.matches("[A-Z2-7]{32}"));
        assertEquals(20, S2Totp.unbase32(secret).length);
        assertNotEquals(secret, S2Totp.newSecret());
        assertThrows(IllegalArgumentException.class, () -> S2Totp.code("not-base32!", 1));
    }

    @Test
    void 등록_주소와_QR_그림() {
        String uri = S2Totp.uri("마당판 관리", "admin", RFC_SECRET);
        assertTrue(uri.startsWith("otpauth://totp/%EB%A7%88%EB%8B%B9%ED%8C%90%20%EA%B4%80%EB%A6%AC:admin?secret=" + RFC_SECRET));
        assertTrue(uri.endsWith("&algorithm=SHA1&digits=6&period=30"));
        String svg = S2Totp.qrSvg(uri, 180);
        assertTrue(svg.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\""));
        assertTrue(svg.contains("width=\"180\""));
        assertTrue(svg.contains("<path d=\"M"));
    }
}
