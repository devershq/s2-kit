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
package io.github.devers2.s2kit.spring;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

/**
 * Content fingerprints of the browser files that S2 libraries ship in their jars ({@code META-INF/resources/<library>/}),
 * used to serve them under a versioned path such as {@code /s2-kit/3f9a12c4d0/js/s2.util.js}.
 * <ul>
 * <li>One fingerprint per library, not per file, so relative imports between modules ({@code ./s2.date.js}) stay under the same path
 * and every module is loaded only once.</li>
 * <li>The fingerprint is computed from the file contents when the application starts: it changes only when a file changes, so
 * neither the library nor its consumers ever edit paths by hand.</li>
 * <li>{@link #isFromJar(String)} is false when the files come from a directory (a local source build); such files may change while the
 * application runs, so they should not be cached for long.</li>
 * </ul>
 * Registered as the {@code s2Static} bean by {@link S2StaticResourcesConfiguration}; templates read the base path with
 * {@code ${@s2Static.base('s2-kit')}}.
 *
 * <p><b>[한국어 설명]</b></p>
 * S2 라이브러리가 jar 에 담아 내보내는 브라우저 파일({@code META-INF/resources/<라이브러리>/})의 내용 지문 —
 * {@code /s2-kit/3f9a12c4d0/js/s2.util.js} 처럼 지문이 들어간 주소로 내보내는 데 쓴다.
 * <ul>
 * <li>파일마다가 아니라 라이브러리마다 하나다. 모듈끼리의 상대 경로 import({@code ./s2.date.js})가 같은 주소 아래에 머물러 모듈이 한 번만 실행된다.</li>
 * <li>앱이 시작할 때 파일 내용으로 계산한다. 파일이 바뀔 때만 바뀌므로 라이브러리도 소비자도 주소를 손으로 고치지 않는다.</li>
 * <li>{@link #isFromJar(String)} 가 false 면 파일이 폴더(로컬 소스 빌드)에서 온 것이다 — 앱이 도는 중에 바뀔 수 있으므로 길게 캐시하지 않는다.</li>
 * </ul>
 * {@link S2StaticResourcesConfiguration} 이 {@code s2Static} 빈으로 등록한다. 템플릿에서는 {@code ${@s2Static.base('s2-kit')}} 로 기준 주소를 읽는다.
 *
 * @author devers2
 * @since 2.2.1
 */
public final class S2StaticResources {

    /** Length of the fingerprint in hex characters | 지문 길이(16진수 글자 수) */
    public static final int FINGERPRINT_LENGTH = 10;

    private final Map<String, Library> libraries;

    private S2StaticResources(Map<String, Library> libraries) {
        this.libraries = Collections.unmodifiableMap(libraries);
    }

    /**
     * Scans {@code classpath*:META-INF/resources/<library>/} for each library and fingerprints the files found.
     * Libraries without files on the classpath are skipped.
     *
     * <p><b>[한국어 설명]</b></p>
     * 라이브러리마다 {@code classpath*:META-INF/resources/<라이브러리>/} 의 파일을 찾아 지문을 만든다. 클래스패스에 파일이 없는 라이브러리는 건너뛴다.
     *
     * @param classLoader class loader to scan (null for the default) | 찾을 클래스 로더(null 이면 기본)
     * @param names       library folder names, e.g. {@code s2-kit} | 라이브러리 폴더 이름(예: {@code s2-kit})
     * @return fingerprints of the libraries found | 찾은 라이브러리의 지문
     */
    public static S2StaticResources scan(ClassLoader classLoader, List<String> names) {
        ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(classLoader);
        Map<String, Library> found = new LinkedHashMap<>();
        for (String name : names) {
            String lib = name.strip();
            if (lib.isEmpty() || !lib.matches("[A-Za-z0-9._-]+")) {
                continue;
            }
            String root = "META-INF/resources/" + lib + "/";
            Map<String, byte[]> files = new TreeMap<>();
            boolean fromJar = true;
            try {
                for (Resource r : resolver.getResources("classpath*:" + root + "**/*")) {
                    String url = r.getURL().toString();
                    int at = url.lastIndexOf(root);
                    if (at < 0 || url.endsWith("/") || !r.isReadable()) {
                        continue; // 폴더
                    }
                    try (InputStream in = r.getInputStream()) {
                        files.put(url.substring(at + root.length()), in.readAllBytes());
                    } catch (IOException e) {
                        continue; // 폴더를 파일처럼 연 경우(파일 시스템) — 읽을 내용이 없다
                    }
                    fromJar &= !"file".equals(r.getURL().getProtocol());
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to scan static resources of " + lib, e);
            }
            if (!files.isEmpty()) {
                found.put(lib, new Library(fingerprint(files), fromJar));
            }
        }
        return new S2StaticResources(found);
    }

    /**
     * Fingerprint of a set of files: the first {@link #FINGERPRINT_LENGTH} hex characters of SHA-256 over the paths and contents in path order.
     *
     * <p><b>[한국어 설명]</b></p>
     * 파일 묶음의 지문 — 경로 순서대로 경로와 내용을 이어 SHA-256 을 구한 앞 {@link #FINGERPRINT_LENGTH} 자(16진수).
     *
     * @param files path to content | 경로 → 내용
     * @return fingerprint | 지문
     */
    public static String fingerprint(Map<String, byte[]> files) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Map.Entry<String, byte[]> e : new TreeMap<>(files).entrySet()) {
                digest.update(e.getKey().getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(e.getValue());
                digest.update((byte) 0);
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) {
                hex.append(String.format("%02x", b));
            }
            return hex.substring(0, FINGERPRINT_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * Names of the libraries found, in the order given to {@link #scan}.
     *
     * <p><b>[한국어 설명]</b></p>
     * 찾은 라이브러리 이름({@link #scan} 에 넘긴 순서).
     *
     * @return library names | 라이브러리 이름
     */
    public List<String> libraries() {
        return List.copyOf(libraries.keySet());
    }

    /**
     * Fingerprint of a library, or null when it was not found.
     *
     * <p><b>[한국어 설명]</b></p>
     * 라이브러리의 지문. 찾지 못했으면 null.
     *
     * @param library library folder name | 라이브러리 폴더 이름
     * @return fingerprint or null | 지문 또는 null
     */
    public String fingerprint(String library) {
        Library lib = libraries.get(library);
        return lib == null ? null : lib.fingerprint;
    }

    /**
     * Whether the library's files come from a jar (false for a directory such as a local source build).
     *
     * <p><b>[한국어 설명]</b></p>
     * 라이브러리 파일이 jar 에서 왔는지(로컬 소스 빌드처럼 폴더에서 왔으면 false).
     *
     * @param library library folder name | 라이브러리 폴더 이름
     * @return true when served from a jar | jar 에서 왔으면 true
     */
    public boolean isFromJar(String library) {
        Library lib = libraries.get(library);
        return lib != null && lib.fromJar;
    }

    /**
     * Base path of a library's files ending with a slash: {@code /s2-kit/3f9a12c4d0/}, or the plain {@code /s2-kit/} when the library was not found.
     * Does not include the servlet context path (use Thymeleaf {@code @{...}} or prepend it).
     * Browser code builds module URLs from it, e.g. {@code import(base + 'js/s2.util.js')}.
     *
     * <p><b>[한국어 설명]</b></p>
     * 라이브러리 파일의 기준 주소(끝에 /) — {@code /s2-kit/3f9a12c4d0/}, 라이브러리를 찾지 못했으면 예전 고정 주소 {@code /s2-kit/}.
     * 서블릿 컨텍스트 경로는 들어 있지 않다(Thymeleaf {@code @{...}} 로 감싸거나 앞에 붙인다).
     * 브라우저 코드는 이것으로 모듈 주소를 만든다(예: {@code import(base + 'js/s2.util.js')}).
     *
     * @param library library folder name | 라이브러리 폴더 이름
     * @return base path | 기준 주소
     */
    public String base(String library) {
        String fp = fingerprint(library);
        return fp == null ? "/" + library + "/" : "/" + library + "/" + fp + "/";
    }

    private static final class Library {
        private final String fingerprint;
        private final boolean fromJar;

        private Library(String fingerprint, boolean fromJar) {
            this.fingerprint = fingerprint;
            this.fromJar = fromJar;
        }
    }
}
