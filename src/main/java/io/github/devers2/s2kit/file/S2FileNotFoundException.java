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

import io.github.devers2.s2util.exception.S2RuntimeException;
import io.github.devers2.s2util.message.S2MessageKey;

/**
 * Thrown by {@link FileManager#readFile} when the store answered that the file does not exist. Any other
 * {@link S2RuntimeException} means the store could not be used — not reachable, too slow, no permission — so a caller can
 * show another file for the first and log or retry the second.
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * {@link FileManager#readFile} 에서 저장소가 그 파일이 없다고 답했을 때 던집니다. 그 밖의 {@link S2RuntimeException} 은 저장소를 쓸 수 없었던
 * 것(붙지 못함·너무 느림·권한 없음)이므로, 없을 때는 다른 파일로 대신하고 쓸 수 없을 때는 기록하거나 다시 하도록 나눌 수 있습니다.
 *
 * @since 1.4.0
 */
public class S2FileNotFoundException extends S2RuntimeException {

    private static final long serialVersionUID = 2817340965128374650L;

    /**
     * Creates the exception with a key for the user-facing message.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 사용자용 문구 키와 함께 예외를 만듭니다.
     * @param message    English message for logs | 로그용 영어 메시지
     * @param cause      Cause ({@code null} allowed) | 원인 ({@code null} 가능)
     * @param messageKey Key of the user-facing message | 사용자용 문구 키
     */
    public S2FileNotFoundException(String message, Throwable cause, S2MessageKey messageKey) {
        super(message, cause, messageKey);
    }

}
