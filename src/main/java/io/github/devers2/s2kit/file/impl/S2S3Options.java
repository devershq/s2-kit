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

import java.time.Duration;
import java.util.Objects;

/**
 * Connection settings for {@link S2S3FileManagerImpl}. Only standard S3 settings — endpoint, region, bucket and keys — so the
 * same code works with AWS S3 and any S3-compatible store (Oracle Cloud Object Storage, Cloudflare R2, MinIO, ...).
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * {@link S2S3FileManagerImpl} 의 접속 설정. 표준 S3 설정(접속 주소·리전·버킷·키)만 받으므로 같은 코드로 AWS S3 와
 * S3 호환 저장소(Oracle Cloud Object Storage, Cloudflare R2, MinIO 등)를 모두 쓴다.
 *
 * <pre>{@code
 * var options = S2S3Options.builder()
 *         .endpoint("https://<account>.r2.cloudflarestorage.com") // AWS S3 면 생략
 *         .region("auto")
 *         .bucket("my-bucket")
 *         .credentials(accessKey, secretKey)
 *         .build();
 * }</pre>
 *
 * @param endpoint  S3 API address; {@code null} for AWS S3 | S3 API 주소. AWS S3 면 {@code null}
 * @param region    Region (S3-compatible stores often accept any value, e.g. {@code auto}) | 리전 (호환 저장소는 아무 값이나 받는 경우가 많음, 예: {@code auto})
 * @param bucket    Bucket name | 버킷 이름
 * @param accessKey Access key; {@code null} uses the SDK default credential chain (env vars, instance role) | 접근 키. {@code null} 이면 SDK 기본 인증(환경 변수·인스턴스 역할)
 * @param secretKey Secret key | 비밀 키
 * @param pathStyle Use {@code endpoint/bucket/key} addresses instead of {@code bucket.endpoint/key} (MinIO, Oracle) | {@code 버킷.주소} 대신 {@code 주소/버킷} 주소를 씀 (MinIO·Oracle)
 * @param keyPrefix Prefix put in front of every object key, e.g. {@code app/} (may be empty) | 모든 객체 키 앞에 붙일 접두어 (예: {@code app/}, 비워도 됨)
 * @param connectTimeout How long to wait for a connection | 연결을 기다리는 시간
 * @param readTimeout    How long to wait for the store to answer or send more data | 저장소가 답하거나 다음 내용을 보내기를 기다리는 시간
 * @param maxAttempts    Attempts per call including the first | 호출마다 해 보는 횟수 (처음 것 포함)
 * @author devers2
 * @since 1.4.0
 */
public record S2S3Options(String endpoint, String region, String bucket, String accessKey, String secretKey, boolean pathStyle,
        String keyPrefix, Duration connectTimeout, Duration readTimeout, int maxAttempts) {

    /** Region used when none is given | 리전을 주지 않았을 때 쓰는 값 */
    public static final String DEFAULT_REGION = "us-east-1";
    /** Default connect timeout, the same as the SDK | 연결을 기다리는 시간의 기본값 (SDK 와 같음) */
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    /** Default read timeout, the same as the SDK | 답을 기다리는 시간의 기본값 (SDK 와 같음) */
    public static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(30);
    /** Default number of attempts, the same as the SDK | 해 보는 횟수의 기본값 (SDK 와 같음) */
    public static final int DEFAULT_MAX_ATTEMPTS = 3;

    public S2S3Options {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalArgumentException("bucket is required");
        }
        if ((accessKey == null || accessKey.isBlank()) != (secretKey == null || secretKey.isBlank())) {
            throw new IllegalArgumentException("accessKey and secretKey must be given together");
        }
        endpoint = blankToNull(endpoint);
        region = region == null || region.isBlank() ? DEFAULT_REGION : region.trim();
        accessKey = blankToNull(accessKey);
        secretKey = blankToNull(secretKey);
        keyPrefix = normalizePrefix(keyPrefix);
        connectTimeout = positive(connectTimeout, DEFAULT_CONNECT_TIMEOUT, "connectTimeout");
        readTimeout = positive(readTimeout, DEFAULT_READ_TIMEOUT, "readTimeout");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be 1 or more: " + maxAttempts);
        }
    }

    /**
     * Starts a builder.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 빌더를 시작한다.
     *
     * @return Builder | 빌더
     */
    public static Builder builder() {
        return new Builder();
    }

    @Override
    public String toString() {
        // 비밀 키는 로그에 남기지 않는다
        return "S2S3Options[endpoint=" + endpoint + ", region=" + region + ", bucket=" + bucket + ", accessKey="
                + (accessKey == null ? null : "***") + ", pathStyle=" + pathStyle + ", keyPrefix=" + keyPrefix + ", connectTimeout="
                + connectTimeout + ", readTimeout=" + readTimeout + ", maxAttempts=" + maxAttempts + "]";
    }

    private static Duration positive(Duration value, Duration defaultValue, String name) {
        if (value == null) {
            return defaultValue;
        }
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /* "app", "/app/", "app//" → "app/", 비었으면 "" */
    private static String normalizePrefix(String prefix) {
        if (prefix == null) {
            return "";
        }
        var trimmed = prefix.trim().replace('\\', '/').replaceAll("/{2,}", "/").replaceAll("^/+|/+$", "");
        if (trimmed.isEmpty()) {
            return "";
        }
        for (var segment : trimmed.split("/")) {
            if (segment.equals("..") || segment.equals(".")) {
                throw new IllegalArgumentException("Invalid keyPrefix: " + prefix);
            }
        }
        return trimmed + "/";
    }

    /**
     * Builder for {@link S2S3Options}.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * {@link S2S3Options} 빌더.
     */
    public static final class Builder {
        private String endpoint;
        private String region;
        private String bucket;
        private String accessKey;
        private String secretKey;
        private boolean pathStyle;
        private String keyPrefix;
        private Duration connectTimeout;
        private Duration readTimeout;
        private int maxAttempts = DEFAULT_MAX_ATTEMPTS;

        private Builder() {
        }

        /**
         * S3 API address; leave unset for AWS S3.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * S3 API 주소. AWS S3 면 두지 않는다.
         *
         * @param endpoint Address, e.g. {@code https://minio.example.com:9000} | 주소
         * @return this
         */
        public Builder endpoint(String endpoint) {
            this.endpoint = endpoint;
            return this;
        }

        /**
         * Region.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 리전.
         *
         * @param region Region, default {@value S2S3Options#DEFAULT_REGION} | 리전
         * @return this
         */
        public Builder region(String region) {
            this.region = region;
            return this;
        }

        /**
         * Bucket name (required).
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 버킷 이름 (필수).
         *
         * @param bucket Bucket | 버킷
         * @return this
         */
        public Builder bucket(String bucket) {
            this.bucket = bucket;
            return this;
        }

        /**
         * Access key and secret key. Leave unset to use the SDK default credential chain.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 접근 키와 비밀 키. 두지 않으면 SDK 기본 인증을 쓴다.
         *
         * @param accessKey Access key | 접근 키
         * @param secretKey Secret key | 비밀 키
         * @return this
         */
        public Builder credentials(String accessKey, String secretKey) {
            this.accessKey = accessKey;
            this.secretKey = secretKey;
            return this;
        }

        /**
         * Uses path-style addresses ({@code endpoint/bucket/key}) — needed by MinIO and Oracle Cloud.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 경로 방식 주소({@code 주소/버킷/키})를 쓴다 — MinIO·Oracle Cloud 에 필요하다.
         *
         * @param pathStyle Whether to use path-style addresses | 경로 방식 여부
         * @return this
         */
        public Builder pathStyle(boolean pathStyle) {
            this.pathStyle = pathStyle;
            return this;
        }

        /**
         * Prefix put in front of every object key.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 모든 객체 키 앞에 붙일 접두어.
         *
         * @param keyPrefix Prefix, e.g. {@code app} | 접두어
         * @return this
         */
        public Builder keyPrefix(String keyPrefix) {
            this.keyPrefix = keyPrefix;
            return this;
        }

        /**
         * How long to wait for a connection.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 연결을 기다리는 시간.
         *
         * @param connectTimeout Timeout, default 2 seconds | 시간 (기본 2초)
         * @return this
         */
        public Builder connectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
            return this;
        }

        /**
         * How long to wait for the store to answer or to send more data. A store that accepts connections but never answers
         * holds a call for about this long times {@link #maxAttempts}, so lower both where someone is waiting for a page. An
         * upload also gets time for its size (128KB per second) on top.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 저장소가 답하거나 다음 내용을 보내기를 기다리는 시간. 연결은 받으면서 답이 없는 저장소는 호출을 이 시간 × {@link #maxAttempts} 쯤 붙들므로,
         * 화면을 기다리는 사람이 있는 곳에서는 둘 다 줄인다. 올리기에는 크기만큼(초당 128KB) 시간을 더 준다.
         *
         * @param readTimeout Timeout, default 30 seconds | 시간 (기본 30초)
         * @return this
         */
        public Builder readTimeout(Duration readTimeout) {
            this.readTimeout = readTimeout;
            return this;
        }

        /**
         * Attempts per call, including the first. Retries follow the SDK: connection errors, timeouts, throttling and 5xx.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 호출마다 해 보는 횟수(처음 것 포함). 다시 하는 경우는 SDK 를 따른다 — 연결 오류·시간 초과·요청 제한·5xx.
         *
         * @param maxAttempts Attempts, default {@value S2S3Options#DEFAULT_MAX_ATTEMPTS} | 횟수
         * @return this
         */
        public Builder maxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
            return this;
        }

        /**
         * Builds the options.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 설정을 만든다.
         *
         * @return Options | 설정
         * @throws IllegalArgumentException When the bucket is missing, only one of the keys is given, or a limit is not positive | 버킷이 없거나 키가 하나만 있거나 제한이 0 이하일 때
         */
        public S2S3Options build() {
            return new S2S3Options(endpoint, region, Objects.requireNonNullElse(bucket, ""), accessKey, secretKey, pathStyle,
                    keyPrefix, connectTimeout, readTimeout, maxAttempts);
        }
    }
}
