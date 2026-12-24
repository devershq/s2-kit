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
package io.github.devers2.s2kit.file;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * 받는 중인 HTTP 응답 본문. 서버가 알린 크기보다 일찍 끝나거나 상한을 넘으면 읽기가 실패하게 해, 저장하는 쪽이 받다 만 파일을 완성된
 * 것으로 저장하지 않고 스스로 치우게 한다 ({@link java.net.HttpURLConnection} 은 연결이 끊겨도 정상적인 끝으로 알린다).
 */
final class RemoteBodyStream extends FilterInputStream {

    private final long expectedBytes;
    private final long maxBytes;
    private long receivedBytes;
    private IOException failure;

    /**
     * @param in            응답 본문
     * @param expectedBytes 서버가 알린 크기 (모르면 음수)
     * @param maxBytes      받을 최대 크기
     */
    RemoteBodyStream(InputStream in, long expectedBytes, long maxBytes) throws IOException {
        super(in);
        this.expectedBytes = expectedBytes;
        this.maxBytes = maxBytes;
        if (expectedBytes > maxBytes) {
            try (in) {
                throw tooLarge(expectedBytes);
            }
        }
    }

    /** 받기가 잘못된 까닭. 문제없었으면 null */
    IOException failure() {
        return failure;
    }

    private IOException tooLarge(long size) {
        return new IOException("The remote file is too large: " + size + " bytes or more, limit " + maxBytes);
    }

    private int received(int count) throws IOException {
        if (count < 0) {
            if (receivedBytes < expectedBytes) {
                failure = new IOException("The download ended early: " + receivedBytes + " of " + expectedBytes + " bytes");
                throw failure;
            }
            return count;
        }
        receivedBytes += count;
        if (receivedBytes > maxBytes) {
            failure = tooLarge(receivedBytes);
            throw failure;
        }
        return count;
    }

    @Override
    public int read() throws IOException {
        int value;
        try {
            value = super.read();
        } catch (IOException e) {
            failure = e;
            throw e;
        }
        received(value < 0 ? -1 : 1);
        return value;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        int count;
        try {
            count = super.read(b, off, len);
        } catch (IOException e) {
            failure = e;
            throw e;
        }
        return received(count);
    }

    @Override
    public long skip(long n) throws IOException {
        // 건너뛴 만큼도 세도록 읽어서 버린다
        var buffer = new byte[(int) Math.max(0, Math.min(n, 8192))];
        return buffer.length == 0 ? 0 : Math.max(0, read(buffer, 0, buffer.length));
    }

    @Override
    public boolean markSupported() {
        return false;
    }
}
