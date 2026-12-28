package io.github.devers2.s2kit.file.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import io.github.devers2.s2util.exception.S2RuntimeException;

/** Settings and object keys, without a store | 저장소 없이 설정과 객체 키 */
class S2S3OptionsTest {

    @Test
    void normalizesSettings() {
        var options = S2S3Options.builder().bucket("b").endpoint(" ").region("").keyPrefix("/app//x/").build();
        assertNull(options.endpoint());
        assertEquals(S2S3Options.DEFAULT_REGION, options.region());
        assertEquals("app/x/", options.keyPrefix());
        assertEquals("", S2S3Options.builder().bucket("b").build().keyPrefix());
        assertEquals(S2S3Options.DEFAULT_CONNECT_TIMEOUT, options.connectTimeout());
        assertEquals(S2S3Options.DEFAULT_READ_TIMEOUT, options.readTimeout());
        assertEquals(S2S3Options.DEFAULT_MAX_ATTEMPTS, options.maxAttempts());
    }

    @Test
    void rejectsIncompleteSettings() {
        assertThrows(IllegalArgumentException.class, () -> S2S3Options.builder().build());
        assertThrows(IllegalArgumentException.class, () -> S2S3Options.builder().bucket("b").credentials("key", null).build());
        assertThrows(IllegalArgumentException.class, () -> S2S3Options.builder().bucket("b").keyPrefix("a/../b").build());
        assertThrows(IllegalArgumentException.class, () -> S2S3Options.builder().bucket("b").connectTimeout(Duration.ZERO).build());
        assertThrows(IllegalArgumentException.class, () -> S2S3Options.builder().bucket("b").readTimeout(Duration.ofSeconds(-1)).build());
        assertThrows(IllegalArgumentException.class, () -> S2S3Options.builder().bucket("b").maxAttempts(0).build());
    }

    @Test
    void hidesTheSecretKey() {
        var text = S2S3Options.builder().bucket("b").credentials("AKIA", "very-secret").build().toString();
        assertFalse(text.contains("very-secret"), text);
        assertFalse(text.contains("AKIA"), text);
    }

    @Test
    void objectKeysStayUnderTheSavePath() {
        try (var files = new S2S3FileManagerImpl(S2S3Options.builder().bucket("b").endpoint("http://127.0.0.1:1")
                .credentials("k", "s").keyPrefix("app").build())) {
            assertEquals("app/img/2026/11/a.jpg", files.objectKey("img/2026/11", "a.jpg"));
            assertEquals("app/img/a.jpg", files.objectKey("/img/", "a.jpg"));
            assertEquals("app/a.jpg", files.objectKey("", "a.jpg"));
            assertThrows(S2RuntimeException.class, () -> files.objectKey("img", "../a.jpg"));
            assertThrows(S2RuntimeException.class, () -> files.objectKey("img", "/etc/passwd"));
            assertThrows(S2RuntimeException.class, () -> files.objectKey("img", ""));
        }
    }
}
