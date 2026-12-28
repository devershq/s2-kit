package io.github.devers2.s2kit.file;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.github.devers2.s2kit.file.impl.S2S3FileManagerImpl;
import io.github.devers2.s2kit.file.impl.S2S3Options;
import io.github.devers2.s2util.exception.S2RuntimeException;
import io.github.devers2.s2util.message.S2Localizable;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * {@link S2S3FileManagerImpl} against an S3-compatible server (Adobe S3Mock). Skipped without Docker or Podman.
 * <p>
 * S3 호환 시험 서버(Adobe S3Mock)로 시험한다. Docker·Podman 이 없으면 건너뛴다.
 * </p>
 */
@Testcontainers(disabledWithoutDocker = true)
class S3IntegrationTest {

    private static final String BUCKET = "s2kit-test";

    @Container
    static final GenericContainer<?> S3 = new GenericContainer<>("docker.io/adobe/s3mock:5.2").withExposedPorts(9090)
            .waitingFor(Wait.forHttp("/").forPort(9090).forStatusCodeMatching(code -> code < 500));

    private static String endpoint() {
        return "http://" + S3.getHost() + ":" + S3.getMappedPort(9090);
    }

    private static S2S3FileManagerImpl files;
    private static S3Client raw;

    @BeforeAll
    static void connect() {
        raw = S3Client.builder().endpointOverride(java.net.URI.create(endpoint())).region(Region.US_EAST_1).forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
        raw.createBucket(b -> b.bucket(BUCKET));
        files = new S2S3FileManagerImpl(S2S3Options.builder().endpoint(endpoint()).pathStyle(true).bucket(BUCKET)
                .credentials("test", "test").keyPrefix("app").build());
    }

    @AfterAll
    static void close() {
        if (files != null) {
            files.close();
        }
        if (raw != null) {
            raw.close();
        }
    }

    @Test
    void writesReadsAndDeletes() throws IOException {
        var bytes = new byte[300_000];
        new java.util.Random(1).nextBytes(bytes);
        assertEquals(bytes.length, files.writeFile(new ByteArrayInputStream(bytes), "img/2026/11", "a.jpg"));
        try (InputStream in = files.readFile("img/2026/11", "a.jpg")) {
            assertArrayEquals(bytes, in.readAllBytes());
        }
        // 접두어가 붙은 키로, 이름에 맞는 형식으로 저장된다
        var head = raw.headObject(b -> b.bucket(BUCKET).key("app/img/2026/11/a.jpg"));
        assertEquals("image/jpeg", head.contentType());

        files.deleteFile("img/2026/11", "a.jpg");
        files.deleteFile("img/2026/11", "a.jpg"); // 없는 것을 지워도 오류가 아니다
        var e = assertThrows(S2FileNotFoundException.class, () -> files.readFile("img/2026/11", "a.jpg"));
        assertEquals("a.jpg을(를) 찾을 수 없습니다.", S2Localizable.findLocalizedMessage(e, Locale.KOREAN).orElseThrow());
    }

    /* 버킷이 없는 것은 파일이 없는 것과 다르다 — 설정이 틀린 것이라 알려야 한다 */
    @Test
    void missingBucketIsNotAMissingFile() {
        try (var other = new S2S3FileManagerImpl(S2S3Options.builder().endpoint(endpoint()).pathStyle(true).bucket("no-such-bucket")
                .credentials("test", "test").build())) {
            var e = assertThrows(S2RuntimeException.class, () -> other.readFile("img", "a.jpg"));
            assertFalse(e instanceof S2FileNotFoundException, e.toString());
        }
    }

    /*
     * 덮어쓰기 금지가 지켜지면 조건부 쓰기(If-None-Match: *)가 저장소에 전달된 것이다(헤더가 없으면 두 번째 쓰기가 성공함).
     * 같은 이름을 동시에 쓸 때 하나만 성공하는 원자성은 저장소(AWS S3·R2 등)가 보장한다 — S3Mock 은 보장하지 않아 여기서 시험하지 않는다.
     */
    @Test
    void overwritesOnlyWhenAsked() throws IOException {
        SftpIntegrationTest.assertOverwriteContract(files, "contract", () -> {
            try (InputStream in = files.readFile("contract", "same.txt")) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Test
    void refusesNamesOutsideTheSavePath() {
        assertThrows(S2RuntimeException.class, () -> files.writeFile(new ByteArrayInputStream(new byte[1]), "img", "../x.txt"));
    }
}
