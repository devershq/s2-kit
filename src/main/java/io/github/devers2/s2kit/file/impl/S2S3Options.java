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
 * @author devers2
 * @since 1.4.0
 */
public record S2S3Options(String endpoint, String region, String bucket, String accessKey, String secretKey, boolean pathStyle,
        String keyPrefix) {

    /** Region used when none is given | 리전을 주지 않았을 때 쓰는 값 */
    public static final String DEFAULT_REGION = "us-east-1";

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
                + (accessKey == null ? null : "***") + ", pathStyle=" + pathStyle + ", keyPrefix=" + keyPrefix + "]";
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
         * Builds the options.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 설정을 만든다.
         *
         * @return Options | 설정
         * @throws IllegalArgumentException When the bucket is missing or only one of the keys is given | 버킷이 없거나 키가 하나만 있을 때
         */
        public S2S3Options build() {
            return new S2S3Options(endpoint, region, Objects.requireNonNullElse(bucket, ""), accessKey, secretKey, pathStyle,
                    keyPrefix);
        }
    }
}
