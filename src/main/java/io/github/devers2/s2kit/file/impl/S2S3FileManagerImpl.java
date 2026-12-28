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
import java.nio.file.Path;
import java.util.Objects;

import io.github.devers2.s2kit.file.FileManager;
import io.github.devers2.s2kit.support.S2FileUtil;
import io.github.devers2.s2kit.support.S2StreamUtil;

/**
 * {@link FileManager} that stores files as objects in AWS S3 or any S3-compatible store (Oracle Cloud Object Storage,
 * Cloudflare R2, MinIO, ...). The object key is {@code keyPrefix + savePath + "/" + saveName}; the bucket plays the role of the
 * root folder, so {@code savePath} is a relative folder such as {@code img/2026/11}.
 * <p>
 * Follows the same rules as the local and SFTP implementations: without {@code overwrite} an existing object is never replaced
 * (a conditional write, {@code If-None-Match: *}, so two writers racing for one name cannot both succeed), names cannot leave
 * {@code savePath}, and a missing object fails with {@code s2kit.file.notFound}. Stores that do not support conditional writes
 * fall back to "check, then write" (not atomic).
 * </p>
 * <p>
 * Every call has a time limit ({@link S2S3Options}), so a store that stops answering cannot hold a caller forever. With the JDK
 * HTTP client, idle connections are reused up to 50 per address: the JDK keeps only 5 and offers just a JVM-wide setting, so
 * {@code http.maxConnections} is set unless the application already did.
 * </p>
 * <p>
 * The AWS SDK is an optional dependency — add {@code software.amazon.awssdk:s3} and
 * {@code software.amazon.awssdk:url-connection-client}. Call {@link #close()} when the manager is no longer needed.
 * </p>
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 파일을 AWS S3 또는 S3 호환 저장소(Oracle Cloud Object Storage, Cloudflare R2, MinIO 등)의 객체로 저장하는 {@link FileManager}.
 * 객체 키는 {@code 키 접두어 + savePath + "/" + saveName} 이다. 버킷이 최상위 폴더 역할을 하므로 {@code savePath} 는
 * {@code img/2026/11} 같은 상대 폴더다.
 * <p>
 * 로컬·SFTP 구현과 같은 규칙을 따른다: {@code overwrite} 가 아니면 있는 객체를 바꾸지 않고(조건부 쓰기 {@code If-None-Match: *} —
 * 같은 이름을 동시에 써도 하나만 성공), 이름이 {@code savePath} 를 벗어날 수 없고, 없는 객체를 읽으면 {@code s2kit.file.notFound}
 * 로 실패한다. 조건부 쓰기를 지원하지 않는 저장소에서는 "확인 후 쓰기"로 바뀐다(원자적이지 않음).
 * </p>
 * <p>
 * 모든 호출에 시간 제한이 있어({@link S2S3Options}) 답을 멈춘 저장소가 부른 쪽을 끝없이 붙들지 않는다. JDK HTTP 클라이언트를 쓰면 쉬는 연결을
 * 주소마다 50개까지 다시 쓴다 — JDK 는 5개만 남기고 JVM 전체 설정뿐이라, 앱이 정해 두지 않았으면 {@code http.maxConnections} 를 정한다.
 * </p>
 * <p>
 * AWS SDK 는 선택 의존성이다 — {@code software.amazon.awssdk:s3} 와 {@code software.amazon.awssdk:url-connection-client} 를 추가한다.
 * 다 쓰면 {@link #close()} 를 부른다.
 * </p>
 *
 * <pre>{@code
 * FileManager files = new S2S3FileManagerImpl(S2S3Options.builder()
 *         .endpoint("https://minio.example.com:9000").pathStyle(true)
 *         .bucket("uploads").credentials(accessKey, secretKey).build());
 * files.writeFile(in, "img/2026/11", "photo.jpg");
 * }</pre>
 *
 * @author devers2
 * @since 1.4.0
 * @see S2S3Options
 */
public class S2S3FileManagerImpl implements FileManager, AutoCloseable {

    /** AWS SDK S3, an optional dependency | 선택 의존성 AWS SDK S3 */
    private static final String SDK_CLASS = "software.amazon.awssdk.services.s3.S3Client";
    private static final String SDK_COORDINATE = "software.amazon.awssdk:s3";
    private static final String HTTP_CLIENT_COORDINATE = "software.amazon.awssdk:url-connection-client";

    private final S2S3Options options;
    /* SDK 클래스는 S2S3Engine 에만 둔다 — SDK 가 없을 때 이 클래스는 불러와져 안내 오류를 낼 수 있어야 한다 */
    private final S2S3Engine engine;

    /**
     * Creates a manager connected with the given settings.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 주어진 설정으로 접속하는 관리자를 만든다.
     *
     * @param options Connection settings | 접속 설정
     * @throws NoClassDefFoundError When the AWS SDK is not on the classpath (names the dependency to add) | AWS SDK 가 없을 때 (추가할 의존성 안내)
     */
    public S2S3FileManagerImpl(S2S3Options options) {
        this.options = Objects.requireNonNull(options, "options");
        requireSdk();
        this.engine = new S2S3Engine(options);
    }

    /**
     * Objects are remote, so paths are checked as {@code /}-separated names.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 객체는 원격이므로 경로를 {@code /} 로 나뉜 이름으로 검사한다.
     *
     * @return {@code true}
     */
    @Override
    public boolean isRemote() {
        return true;
    }

    /**
     * Stores the data as an object. See the class description for the overwrite rule.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 데이터를 객체로 저장한다. 덮어쓰기 규칙은 클래스 설명을 본다.
     *
     * @param fileData  Data (closed by this method) | 저장할 데이터 (이 메서드가 닫음)
     * @param savePath  Relative folder | 상대 폴더
     * @param saveName  File name | 파일명
     * @param overwrite Replace an existing object | 있는 객체를 바꿀지
     * @return Stored size in bytes | 저장한 크기 (바이트)
     * @throws io.github.devers2.s2kit.file.S2FileExistsException When the object exists and {@code overwrite} is false | 객체가 있고 덮어쓰지 않을 때
     * @throws io.github.devers2.s2util.exception.S2RuntimeException When the name is invalid or the store fails | 이름이 잘못됐거나 저장에 실패했을 때
     */
    @Override
    public long writeFile(InputStream fileData, String savePath, String saveName, boolean overwrite) {
        if (fileData == null) {
            throw new IllegalArgumentException("fileData is required");
        }
        String key;
        try {
            key = objectKey(savePath, saveName);
        } catch (RuntimeException e) {
            S2StreamUtil.closeStream(fileData); // 경로가 잘못돼도 약속대로 닫는다
            throw e;
        }
        return engine.write(fileData, key, saveName, overwrite);
    }

    /**
     * Stores a local file as an object, sending it directly instead of copying it to a temporary file first. An interrupted
     * upload is not resumed: a failed call stores nothing, and the next one sends the whole file.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 로컬 파일을 임시 파일에 옮겨 담지 않고 바로 보내 객체로 저장한다. 이어 쓰기는 하지 않는다 — 실패하면 아무것도 저장되지 않고,
     * 다음 호출이 처음부터 다시 보낸다.
     *
     * @param source    Local file | 로컬 파일
     * @param savePath  Relative folder | 상대 폴더
     * @param saveName  File name | 파일명
     * @param overwrite Replace an existing object | 있는 객체를 바꿀지
     * @param resumeKey Not used | 쓰지 않음
     * @return Stored size in bytes | 저장한 크기 (바이트)
     */
    @Override
    public long writeFile(Path source, String savePath, String saveName, boolean overwrite, String resumeKey) {
        return engine.write(source, objectKey(savePath, saveName), saveName, overwrite);
    }

    /**
     * Opens the object for reading; the caller closes the stream.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 객체를 읽는 스트림을 연다. 받은 쪽이 닫는다.
     *
     * @param savePath Relative folder | 상대 폴더
     * @param saveName File name | 파일명
     * @return Object content | 객체 내용
     * @throws io.github.devers2.s2kit.file.S2FileNotFoundException When the object does not exist | 객체가 없을 때
     * @throws io.github.devers2.s2util.exception.S2RuntimeException When the store cannot be read | 저장소를 읽지 못할 때
     */
    @Override
    public InputStream readFile(String savePath, String saveName) {
        return engine.read(objectKey(savePath, saveName), saveName);
    }

    /**
     * Deletes the object; deleting a missing object is not an error.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 객체를 지운다. 없는 객체를 지워도 오류가 아니다.
     *
     * @param savePath Relative folder | 상대 폴더
     * @param saveName File name | 파일명
     */
    @Override
    public void deleteFile(String savePath, String saveName) {
        engine.delete(objectKey(savePath, saveName), saveName);
    }

    /**
     * Releases the HTTP connections.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * HTTP 연결을 놓는다.
     */
    @Override
    public void close() {
        engine.close();
    }

    @Override
    public String toString() {
        return "S2S3FileManagerImpl[" + options + "]";
    }

    /* savePath 를 벗어나지 않는지 검사하고, 앞의 "/" 를 떼어 접두어를 붙인다 — 버킷이 최상위라 절대 경로가 따로 없다 */
    String objectKey(String savePath, String saveName) {
        if (savePath == null) {
            throw new IllegalArgumentException("savePath is required");
        }
        var path = S2FileUtil.resolveRemoteWithin(savePath, saveName);
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        return options.keyPrefix() + path;
    }

    private static void requireSdk() {
        try {
            Class.forName(SDK_CLASS, false, S2S3FileManagerImpl.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            throw new NoClassDefFoundError("Error: the dependency (" + SDK_COORDINATE + ") required by S2S3FileManagerImpl is missing.\n"
                    + "Add the library as an implementation dependency in Gradle or Maven, together with " + HTTP_CLIENT_COORDINATE
                    + ". (Gradle: implementation(\"" + SDK_COORDINATE + ":<version>\"), implementation(\"" + HTTP_CLIENT_COORDINATE
                    + ":<version>\"))");
        }
    }
}
