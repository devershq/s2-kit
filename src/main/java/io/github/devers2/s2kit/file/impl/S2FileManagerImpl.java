/**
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
package io.github.devers2.s2kit.file.impl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import io.github.devers2.s2kit.S2KitMessages;
import io.github.devers2.s2util.exception.S2RuntimeException;
import io.github.devers2.s2kit.file.FileManager;
import io.github.devers2.s2kit.file.S2FileExistsException;
import io.github.devers2.s2kit.file.S2FileNotFoundException;
import io.github.devers2.s2kit.support.S2FileUtil;

/**
 * s2's utilities
 * 파일 관리 유틸리티 클래스 파일 업로드, 다운로드, 파일 정보 확인 및 파일 시스템 관련 기능 제공
 *
 * @author devers2
 * @version 1.0
 * @since 2025. 02. 01.
 */
public class S2FileManagerImpl implements FileManager {

    // private static final S2Logger logger = S2LogManager.getLogger(S2FileManagerImpl.class);

    /**
     * 원격 여부
     *
     * @return 원격 여부
     */
    public boolean isRemote() {
        return false;
    }

    /**
     * 파일을 지정된 저장 경로에 작성합니다. 덮어쓰지 않을 때는 파일 생성과 존재 확인이 한 번에 이뤄지므로(CREATE_NEW) 동시에 같은 이름으로
     * 저장해도 하나만 성공합니다. 덮어쓸 때는 같은 폴더의 숨김 임시 파일에 다 쓴 뒤 바꾸므로, 중간에 실패해도 기존 파일이 그대로 남습니다.
     *
     * @param fileData  저장할 파일 데이터 (InputStream, 이 메서드가 닫음)
     * @param savePath  저장 경로
     * @param saveName  저장할 파일명
     * @param overwrite true 면 같은 이름의 파일을 덮어씀
     * @return 저장된 파일의 크기(바이트 단위)
     * @throws S2RuntimeException 같은 이름의 파일이 있거나(덮어쓰지 않을 때), 경로가 벗어나거나, 저장에 실패했을 때
     */
    @Override
    public long writeFile(InputStream fileData, String savePath, String saveName, boolean overwrite) {
        if (fileData == null) {
            throw new IllegalArgumentException("fileData and savePath are required");
        }
        // 경로가 잘못됐을 때도 스트림을 닫도록 검사를 try 안에서 한다
        try (var in = fileData) {
            if (savePath == null || savePath.isBlank()) {
                throw new IllegalArgumentException("fileData and savePath are required");
            }
            return write(in, resolveSafePath(savePath, saveName), overwrite);
        } catch (IOException e) {
            throw saveFailed(savePath, saveName, e);
        }
    }

    private static long write(InputStream in, Path target, boolean overwrite) {
        try {
            Files.createDirectories(target.getParent());
            if (overwrite) {
                return replace(in, target);
            }
            try {
                // Files.copy without REPLACE_EXISTING creates the file with CREATE_NEW (atomic) | REPLACE_EXISTING 없이는 CREATE_NEW 로 생성 (원자적)
                return Files.copy(in, target);
            } catch (FileAlreadyExistsException e) {
                throw new S2FileExistsException("File already exists: " + target, e,
                        S2KitMessages.key("s2kit.file.exists", target.getFileName()));
            } catch (IOException | RuntimeException e) {
                // Remove the partial file this call created | 이 호출이 만든 불완전한 파일 삭제
                Files.deleteIfExists(target);
                throw e;
            }
        } catch (IOException e) {
            throw saveFailed(target, target.getFileName(), e);
        }
    }

    private static S2RuntimeException saveFailed(Object target, Object name, IOException e) {
        return new S2RuntimeException("Cannot save the file: " + target + " (" + e.getMessage() + ")", e,
                S2KitMessages.key("s2kit.file.saveFailed", name));
    }

    /** 임시 파일에 다 쓴 뒤 대상을 바꾼다. createTempFile 은 권한을 소유자 전용(0600)으로 만들므로 쓰지 않는다. */
    private static long replace(InputStream in, Path target) throws IOException {
        var temp = target.resolveSibling("." + UUID.randomUUID() + ".s2part");
        try {
            var size = Files.copy(in, temp);
            S2FileUtil.move(temp, target, true);
            return size;
        } finally {
            Files.deleteIfExists(temp); // 옮긴 뒤에는 없으므로 실패했을 때만 지워진다
        }
    }

    /**
     * 작성된 파일로부터 데이터를 읽어온다.
     *
     * @param savePath 저장 경로
     * @param saveName 저장 파일명
     * @return 파일 내용을 담은 InputStream
     */
    public InputStream readFile(String savePath, String saveName) {
        var file = resolveSafePath(savePath, saveName);
        // 있는지 확인할 수 없는 것(폴더 권한 등)은 없는 것이 아니다 — notExists 는 없다고 확인됐을 때만 true
        if (Files.notExists(file) || Files.isDirectory(file)) {
            throw new S2FileNotFoundException("File not found: " + file, null, S2KitMessages.key("s2kit.file.notFound", saveName));
        }
        return S2FileUtil.fileToInputStream(file);
    }

    /**
     * 지정된 경로의 파일을 삭제한다.
     *
     * @param savePath 저장 경로
     * @param saveName 저장 파일명
     */
    @Override
    public void deleteFile(String savePath, String saveName) {
        S2FileUtil.delete(resolveSafePath(savePath, saveName));
    }

    /**
     * savePath 하위로 경로가 벗어나지 않도록 검증한 뒤 대상 파일 경로를 반환한다. (Path Traversal 방지)
     *
     * @param savePath 저장 경로
     * @param saveName 저장 파일명
     * @return 검증된 대상 파일 경로
     */
    private static Path resolveSafePath(String savePath, String saveName) {
        return S2FileUtil.resolveWithin(Paths.get(savePath), saveName);
    }

}
