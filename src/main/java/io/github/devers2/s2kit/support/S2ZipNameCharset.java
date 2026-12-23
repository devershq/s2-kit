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

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;

/**
 * Decodes the entry names of a ZIP file: UTF-8, or CP949 when the bytes are not valid UTF-8 (Korean archives made on
 * Windows). Names flagged as UTF-8 in the archive never reach this charset.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * ZIP 항목 이름을 읽는 문자셋: UTF-8 로 읽고, UTF-8 이 아닌 바이트면 CP949(윈도우에서 만든 한글 ZIP)로 읽습니다. ZIP 에 UTF-8 표시가 있는
 * 이름은 JDK 가 직접 UTF-8 로 읽으므로 여기로 오지 않습니다.
 */
final class S2ZipNameCharset extends Charset {

    static final Charset INSTANCE = new S2ZipNameCharset();

    /** CP949 는 jdk.charsets 모듈에 있어, 줄인 런타임(jlink)에는 없을 수 있다 (없으면 UTF-8 만) */
    private static final Charset CP949 = Charset.isSupported("MS949") ? Charset.forName("MS949") : null;

    private S2ZipNameCharset() {
        super("x-s2-zip-name", null);
    }

    @Override
    public boolean contains(Charset charset) {
        return StandardCharsets.UTF_8.contains(charset);
    }

    @Override
    public CharsetEncoder newEncoder() {
        return StandardCharsets.UTF_8.newEncoder();
    }

    @Override
    public CharsetDecoder newDecoder() {
        return new CharsetDecoder(this, 1f, 1f) {
            /* 이름 하나가 통째로 들어온다. 자리가 모자라면 읽지 않은 채 OVERFLOW 를 알려 더 큰 버퍼로 다시 불리게 한다 */
            @Override
            protected CoderResult decodeLoop(ByteBuffer in, CharBuffer out) {
                if (!in.hasRemaining()) {
                    return CoderResult.UNDERFLOW;
                }
                var name = decodeName(in, StandardCharsets.UTF_8);
                if (name == null && CP949 != null) {
                    name = decodeName(in, CP949);
                }
                if (name == null) {
                    return CoderResult.malformedForLength(1);
                }
                if (out.remaining() < name.remaining()) {
                    return CoderResult.OVERFLOW;
                }
                out.put(name);
                in.position(in.limit());
                return CoderResult.UNDERFLOW;
            }
        };
    }

    /** 바이트를 읽지 않은 상태로 두고 해석한다. 그 문자셋이 아니면 null */
    private static CharBuffer decodeName(ByteBuffer in, Charset charset) {
        try {
            return charset.newDecoder().decode(in.duplicate());
        } catch (CharacterCodingException e) {
            return null;
        }
    }
}
