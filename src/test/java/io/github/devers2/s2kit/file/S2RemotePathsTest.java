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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.devers2.s2kit.file.impl.S2RemotePaths;

/** SFTP 두 구현이 함께 쓰는 원격 경로 규칙 — 내장 SSH 서버는 홈이 "/" 라 상대·절대 경로 차이를 가리지 못해 따로 본다 */
class S2RemotePathsTest {

    @Test
    void relativePathsStayRelative() {
        assertEquals(List.of("/a", "/a/b"), S2RemotePaths.withParents("/a//b/"));
        assertEquals(List.of("a", "a/b"), S2RemotePaths.withParents("a/b"));
        assertEquals(List.of(), S2RemotePaths.withParents("/"));

        assertEquals("/a/b", S2RemotePaths.parentOf("/a/b/c.txt"));
        assertEquals("/", S2RemotePaths.parentOf("/c.txt"));
        assertNull(S2RemotePaths.parentOf("c.txt"));
    }

    @Test
    void partFilesSitNextToTheTarget() {
        assertEquals("/a/.c.txt.key-1.s2part", S2RemotePaths.partOf("/a/c.txt", "key-1"));
        assertEquals(".c.txt.k.s2part", S2RemotePaths.partOf("c.txt", "k"));
        assertThrows(IllegalArgumentException.class, () -> S2RemotePaths.partOf("c.txt", "../k"));
    }
}
