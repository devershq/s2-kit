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
package io.github.devers2.s2kit.file.impl;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import io.github.devers2.s2kit.support.S2FileUtil;
import io.github.devers2.s2kit.support.S2StreamUtil;

/**
 * Remote path rules shared by the two SFTP managers (JSch and Spring). Internal: not meant to be used by applications.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * SFTP 구현 두 개(JSch·Spring)가 함께 쓰는 원격 경로 규칙. 두 구현이 같은 이름의 부분 파일·폴더를 쓰게 합니다. 내부용이며 애플리케이션에서 직접
 * 쓰지 않습니다.
 */
public final class S2RemotePaths {

    private S2RemotePaths() {
    }

    /**
     * 저장할 원격 경로를 정한다. 경로가 잘못됐으면 저장이 닫기로 한 {@code data} 를 닫고 예외를 던진다.
     *
     * @param data     저장할 데이터 (null 허용)
     * @param savePath 저장 경로
     * @param saveName 저장할 파일명
     * @return {@link S2FileUtil#resolveRemoteWithin}이 돌려준 경로
     */
    public static String resolveForWrite(InputStream data, String savePath, String saveName) {
        try {
            return S2FileUtil.resolveRemoteWithin(savePath, saveName);
        } catch (RuntimeException e) {
            S2StreamUtil.closeStream(data);
            throw e;
        }
    }

    /**
     * 대상 옆의 숨김 부분 파일 경로를 반환한다: {@code <폴더>/.<이름>.<resumeKey>.s2part}
     *
     * @param target    대상 파일 경로
     * @param resumeKey 이어 쓰기 키
     * @return 부분 파일 경로
     * @throws IllegalArgumentException 키가 영문·숫자·{@code -}·{@code _} 1~64자가 아닐 때
     */
    public static String partOf(String target, String resumeKey) {
        if (!resumeKey.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("resumeKey must be 1-64 letters, digits, '-' or '_': " + resumeKey);
        }
        var index = target.lastIndexOf('/');
        return target.substring(0, index + 1) + "." + target.substring(index + 1) + "." + resumeKey + ".s2part";
    }

    /**
     * 정규화된 원격 파일 경로의 상위 폴더를 반환한다.
     *
     * @param remoteFilePath {@link S2FileUtil#resolveRemoteWithin}이 돌려준 경로
     * @return 상위 폴더 경로. 접속 계정의 홈이면 null
     */
    public static String parentOf(String remoteFilePath) {
        var index = remoteFilePath.lastIndexOf('/');
        if (index < 0) {
            return null;
        }
        return index == 0 ? "/" : remoteFilePath.substring(0, index);
    }

    /**
     * 폴더와 그 상위 폴더를 위에서부터 늘어놓는다. 없는 폴더를 차례로 만들 때 쓴다. 예: {@code /a/b} → {@code /a}, {@code /a/b}
     *
     * @param dir 폴더 경로
     * @return 위에서부터의 폴더 경로 (루트·빈 경로면 빈 목록)
     */
    public static List<String> withParents(String dir) {
        var result = new ArrayList<String>();
        var current = new StringBuilder();
        // 상대 경로는 접속 계정의 홈 기준이므로 앞에 "/" 를 붙이지 않는다 (붙이면 파일과 다른 곳에 폴더가 생김)
        var absolute = dir.startsWith("/");
        for (var folder : dir.split("/")) {
            if (folder.isBlank()) {
                continue;
            }
            if (absolute || current.length() > 0) {
                current.append('/');
            }
            result.add(current.append(folder).toString());
        }
        return result;
    }
}
