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
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

import io.github.devers2.s2kit.S2KitMessages;
import io.github.devers2.s2kit.file.S2FileExistsException;
import io.github.devers2.s2kit.file.S2FileNotFoundException;
import io.github.devers2.s2util.core.S2Util;
import io.github.devers2.s2util.exception.S2RuntimeException;
import io.github.devers2.s2util.log.S2LogManager;
import io.github.devers2.s2util.log.S2Logger;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * The part of {@link S2S3FileManagerImpl} that touches the AWS SDK. The JVM cannot load this class without the SDK, so
 * {@link S2S3FileManagerImpl} checks for the SDK first and only then creates it.
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * {@link S2S3FileManagerImpl} 중 AWS SDK 를 쓰는 부분. SDK 가 없으면 JVM 이 이 클래스를 불러오지 못하므로,
 * {@link S2S3FileManagerImpl} 가 SDK 를 먼저 확인한 뒤에만 만든다.
 */
final class S2S3Engine implements AutoCloseable {

    private static final S2Logger logger = S2LogManager.getLogger(S2S3Engine.class);

    private static final String URL_CONNECTION_CLIENT = "software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient";

    /** 쉬는 연결을 주소마다 몇 개까지 남겨 다시 쓸지 정하는 JDK 설정 */
    private static final String IDLE_CONNECTIONS = "http.maxConnections";
    /** 올리기가 적어도 이만큼은 빠르다고 본다(초당 바이트) — 이보다 느리면 멈춘 것으로 보고 끊는다 */
    private static final long UPLOAD_SPEED = 128 * 1024;

    private final S3Client client;
    private final String bucket;
    private final Duration callTimeout;
    private final long uploadSpeed;
    /* 조건부 쓰기(If-None-Match)를 지원하지 않는 저장소로 확인되면 true — 그 뒤로는 확인 후 쓰기 */
    private volatile boolean conditionalWriteUnsupported;

    S2S3Engine(S2S3Options options) {
        this(options, UPLOAD_SPEED);
    }

    /** @param uploadSpeed 올리기가 적어도 이만큼은 빠르다고 보는 값(초당 바이트) */
    S2S3Engine(S2S3Options options, long uploadSpeed) {
        this.bucket = options.bucket();
        this.uploadSpeed = uploadSpeed;
        this.callTimeout = options.connectTimeout().plus(options.readTimeout());
        var builder = S3Client.builder()
                .region(Region.of(options.region()))
                .forcePathStyle(options.pathStyle())
                // SDK 2.30 부터 기본으로 붙는 새 체크섬을 일부 S3 호환 저장소가 거절한다 — 저장소가 요구할 때만 쓴다
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                // 한 번에 하나씩 거는 제한 — 내려받기는 답이 오기 시작할 때까지만 센다(내용은 받는 쪽이 읽는 만큼 걸림)
                .overrideConfiguration(config -> config.apiCallAttemptTimeout(callTimeout)
                        .retryStrategy(retry -> retry.maxAttempts(options.maxAttempts())));
        if (isPresent(URL_CONNECTION_CLIENT)) {
            // 가벼운 JDK HTTP 클라이언트 — SDK 기본 클라이언트(Apache·Netty)와 함께 있어도 이것으로 정한다
            builder.httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(options.connectTimeout())
                    .socketTimeout(options.readTimeout()));
            keepMoreIdleConnections();
        }
        if (options.endpoint() != null) {
            builder.endpointOverride(URI.create(options.endpoint()));
        }
        if (options.accessKey() != null) {
            builder.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(options.accessKey(), options.secretKey())));
        }
        this.client = builder.build();
    }

    long write(InputStream data, String key, String name, boolean overwrite) {
        Path temp = null;
        try (var in = data) {
            // S3 는 올리기 전에 크기를 알아야 한다 — 임시 파일에 받아 두고 보낸다(메모리에 다 올리지 않음)
            temp = Files.createTempFile("s2s3-", ".part");
            var size = Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            put(temp, size, key, name, overwrite);
            return size;
        } catch (IOException | SdkException e) {
            throw new S2RuntimeException("Cannot save the object: " + key + " (" + e.getMessage() + ")", e,
                    S2KitMessages.key("s2kit.file.saveFailed", name));
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // 임시 폴더 정리는 운영체제에 맡긴다
                }
            }
        }
    }

    long write(Path source, String key, String name, boolean overwrite) {
        try {
            var size = Files.size(source);
            put(source, size, key, name, overwrite);
            return size;
        } catch (IOException | SdkException e) {
            throw new S2RuntimeException("Cannot save the object: " + key + " (" + e.getMessage() + ")", e,
                    S2KitMessages.key("s2kit.file.saveFailed", name));
        }
    }

    private void put(Path file, long size, String key, String name, boolean overwrite) {
        // 저장소가 받다가 멈추면 보내는 쪽은 끝없이 기다린다(JDK 에는 쓰기 시간 제한이 없음) — 크기에 맞춰 한도를 둔다
        var limit = callTimeout.plusMillis(size * 1000 / uploadSpeed);
        var request = PutObjectRequest.builder().bucket(bucket).key(key).contentLength(size).contentType(contentType(name))
                .overrideConfiguration(config -> config.apiCallAttemptTimeout(limit));
        if (overwrite) {
            client.putObject(request.build(), RequestBody.fromFile(file));
            return;
        }
        if (!conditionalWriteUnsupported) {
            try {
                client.putObject(request.ifNoneMatch("*").build(), RequestBody.fromFile(file));
                return;
            } catch (S3Exception e) {
                // 412: 이미 있음, 409: 같은 이름을 다른 쪽이 동시에 쓰는 중(AWS) — 둘 다 이쪽은 실패
                if (e.statusCode() == 412 || e.statusCode() == 409) {
                    throw exists(key, name, e);
                }
                if (!isNotImplemented(e)) {
                    throw e;
                }
                conditionalWriteUnsupported = true;
                if (logger.isWarnEnabled()) {
                    if (S2Util.isKorean()) {
                        logger.warn("S3 저장소가 조건부 쓰기(If-None-Match)를 지원하지 않아 확인 후 쓰기로 바꿉니다(원자적이지 않음). 버킷: {}", bucket);
                    } else {
                        logger.warn("The S3 store does not support conditional writes (If-None-Match); falling back to check-then-write"
                                + " (not atomic). Bucket: {}", bucket);
                    }
                }
            }
        }
        if (exists(key)) {
            throw exists(key, name, null);
        }
        client.putObject(request.build(), RequestBody.fromFile(file));
    }

    InputStream read(String key, String name) {
        try {
            return client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (NoSuchKeyException e) {
            throw notFound(key, name, e);
        } catch (S3Exception e) {
            if (e.statusCode() == 404 && !"NoSuchBucket".equals(errorCode(e))) { // 버킷이 없는 것은 설정이 틀린 것이다
                throw notFound(key, name, e);
            }
            throw new S2RuntimeException("Cannot read the object: " + key + " (" + e.getMessage() + ")", e,
                    S2KitMessages.key("s2kit.file.downloadFailed", name));
        } catch (SdkException e) {
            throw new S2RuntimeException("Cannot read the object: " + key + " (" + e.getMessage() + ")", e,
                    S2KitMessages.key("s2kit.file.downloadFailed", name));
        }
    }

    void delete(String key, String name) {
        try {
            client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (SdkException e) {
            throw new S2RuntimeException("Cannot delete the object: " + key + " (" + e.getMessage() + ")", e,
                    S2KitMessages.key("s2kit.file.deleteFailed", name));
        }
    }

    @Override
    public void close() {
        client.close();
    }

    private boolean exists(String key) {
        try {
            client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    private static boolean isNotImplemented(S3Exception e) {
        return e.statusCode() == 501 || "NotImplemented".equals(errorCode(e));
    }

    private static String errorCode(S3Exception e) {
        return e.awsErrorDetails() == null ? null : e.awsErrorDetails().errorCode();
    }

    /**
     * JDK 는 쉬는 연결을 주소마다 5개만 남긴다 — 그보다 많이 겹치면 대부분의 요청이 연결을 새로 맺는다(https 면 그때마다 인증까지).
     * 클라이언트마다 정할 수 없고 JVM 전체 값뿐이라, 앱이 정해 두지 않았을 때만 늘린다.
     */
    private static void keepMoreIdleConnections() {
        if (System.getProperty(IDLE_CONNECTIONS) == null) {
            System.setProperty(IDLE_CONNECTIONS, "50");
        }
    }

    private static S2FileExistsException exists(String key, String name, Throwable cause) {
        return new S2FileExistsException("Object already exists: " + key, cause, S2KitMessages.key("s2kit.file.exists", name));
    }

    private static S2FileNotFoundException notFound(String key, String name, Throwable cause) {
        return new S2FileNotFoundException("Object not found: " + key, cause, S2KitMessages.key("s2kit.file.notFound", name));
    }

    private static String contentType(String name) {
        var type = URLConnection.guessContentTypeFromName(name);
        return type == null ? "application/octet-stream" : type;
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, S2S3Engine.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
