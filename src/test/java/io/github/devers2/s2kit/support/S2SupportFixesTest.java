package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.devers2.s2util.exception.S2RuntimeException;

/**
 * Regression tests for defects found in the full code review of the support package.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * support 패키지 전체 정독에서 찾은 결함의 회귀 시험입니다.
 */
class S2SupportFixesTest {

    @TempDir
    Path dir;

    // 대상이 없을 때 Files.isSameFile 이 NoSuchFileException 을 던져 새 경로로 복사·이동이 실패했다.
    @Test
    void copyAndMoveToNewPath() throws IOException {
        var source = Files.writeString(dir.resolve("a.txt"), "x");
        var copied = dir.resolve("sub/b.txt");
        S2FileUtil.copy(source, copied, false);
        assertEquals("x", Files.readString(copied));

        var moved = dir.resolve("c.txt");
        S2FileUtil.move(source, moved, false);
        assertTrue(Files.notExists(source));
        assertEquals("x", Files.readString(moved));

        var tree = Files.createDirectories(dir.resolve("tree/inner"));
        Files.writeString(tree.resolve("f.txt"), "y");
        S2FileUtil.copy(dir.resolve("tree"), dir.resolve("tree2"), false);
        assertEquals("y", Files.readString(dir.resolve("tree2/inner/f.txt")));
    }

    // ATOMIC_MOVE 는 리눅스에서 기존 파일을 덮어쓰므로 overwrite=false 인데도 대상이 바뀌었다.
    @Test
    void moveKeepsTheExistingFileUnlessAsked() throws IOException {
        var source = Files.writeString(dir.resolve("new.txt"), "new");
        var target = Files.writeString(dir.resolve("old.txt"), "old");
        assertThrows(FileAlreadyExistsException.class, () -> S2FileUtil.move(source, target, false));
        assertEquals("old", Files.readString(target));
        assertEquals("new", Files.readString(source));

        S2FileUtil.move(source, target, true);
        assertEquals("new", Files.readString(target));
        assertTrue(Files.notExists(source));
    }

    // 복사하면서 만든 폴더를 다시 복사해 경로 길이 한도까지 끝없이 만들었다.
    @Test
    void aDirectoryIsNotCopiedOrMovedIntoItself() throws IOException {
        var tree = Files.createDirectories(dir.resolve("self"));
        Files.writeString(tree.resolve("f.txt"), "y");
        assertThrows(FileSystemException.class, () -> S2FileUtil.copy(tree, tree.resolve("a/b"), false));
        assertThrows(FileSystemException.class, () -> S2FileUtil.copy(tree, dir.resolve("self/../self/a"), true));
        assertThrows(FileSystemException.class, () -> S2FileUtil.move(tree, tree.resolve("a/b"), false));
        try (var files = Files.list(tree)) {
            assertEquals(List.of(tree.resolve("f.txt")), files.toList(), "nothing is created or removed");
        }

        // 이름만 비슷한 옆 폴더는 하위 폴더가 아니다
        S2FileUtil.copy(tree, dir.resolve("self2"), false);
        assertEquals("y", Files.readString(dir.resolve("self2/f.txt")));

        // 폴더를 가리키는 링크는 그 폴더 안으로 옮겨도 링크만 옮겨진다
        var link = Files.createSymbolicLink(dir.resolve("link"), tree.toAbsolutePath());
        S2FileUtil.move(link, tree.resolve("link"), false);
        assertTrue(Files.isSymbolicLink(tree.resolve("link")));
    }

    // REPLACE_EXISTING 은 빈 폴더도 지우므로 폴더가 같은 이름의 파일로 바뀌었다.
    @Test
    void aFileDoesNotReplaceADirectory() throws IOException {
        var source = Files.writeString(dir.resolve("file.txt"), "x");
        var empty = Files.createDirectories(dir.resolve("empty"));
        assertThrows(FileAlreadyExistsException.class, () -> S2FileUtil.copy(source, empty, true));
        assertThrows(FileAlreadyExistsException.class, () -> S2FileUtil.move(source, empty, true));
        assertTrue(Files.isDirectory(empty));
        assertEquals("x", Files.readString(source));
    }

    enum Grade {
        LOW, HIGH
    }

    // enum·Timestamp 는 Comparable 을 상위 클래스(Enum·Date)에서 물려받아 직접 구현 인터페이스가 없다.
    @Test
    void compareUsesInheritedComparable() {
        assertTrue(S2TypeUtil.compare(Grade.LOW, Grade.HIGH) < 0);
        assertTrue(S2TypeUtil.compare(new Timestamp(2000), new Timestamp(1000)) > 0);
    }

    static class Plain {
    }

    // 컨텍스트 클래스 로더에서 보이지 않는 클래스도 넘겨받은 클래스로 만든다.
    @Test
    void createInstanceFallsBackWhenContextLoaderCannotSeeClass() throws IOException {
        var thread = Thread.currentThread();
        var previous = thread.getContextClassLoader();
        try (var isolated = new URLClassLoader(new URL[0], null)) {
            thread.setContextClassLoader(isolated);
            assertInstanceOf(Plain.class, S2TypeUtil.createInstance(Plain.class));
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    // 터키어 로케일에서 "I".toLowerCase() 는 점 없는 'ı' 가 된다.
    @Test
    void lowerCaseIgnoresDefaultLocale() {
        var previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"));
            assertEquals("gif", S2FileUtil.getExtension("IMAGE.GIF", true));
            assertTrue(S2ServletUtil.isMobile("Mozilla/5.0 (IPHONE; CPU OS 17_0)"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    // 순환이 아닌 반복(같은 객체가 두 번)은 두 번 모두 모은다.
    @Test
    void getValueAllCollectsRepeatedObjects() {
        Map<String, Object> item = new HashMap<>();
        item.put("id", "a");
        var ids = S2ServletUtil.getValueAll(List.of(item, item), null, "id");
        assertEquals(List.of("a", "a"), ids);
    }

    // 경로 중간의 "word/"·"version.xml" 은 docx·hwpx 표시가 아니다.
    @Test
    void zipTypeLooksAtRootEntriesOnly() throws IOException {
        assertEquals("zip", S2FileUtil.detectExtension(zip("keyword/a.txt", "app/version.xml")));
        assertEquals("docx", S2FileUtil.detectExtension(zip("word/document.xml")));
        assertEquals("hwpx", S2FileUtil.detectExtension(zip("version.xml", "Contents/header.xml")));
    }

    private static byte[] zip(String... names) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write("x".getBytes(StandardCharsets.US_ASCII));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    // 쿼리를 자르기 전의 첫 경로를 써서 인자가 하나면 쿼리가 두 번 붙었고, file:/home/x 는 첫 폴더를 서버 이름으로 보고 버렸다.
    @Test
    void joinPathsKeepsTheQueryOnceAndEveryFileFolder() {
        assertEquals("/a?x=1", S2FileUtil.joinPaths("/a?x=1"));
        assertEquals("https://h/a?x=1#top", S2FileUtil.joinPaths("https://h/a?x=1#top"));
        assertEquals("https://h/a/b?x=1", S2FileUtil.joinPaths("https://h/a", "b?x=1"));
        assertEquals("file:///home/user/x/y", S2FileUtil.joinPaths("file:/home/user/x", "y"));
        assertEquals("file:///home/user/x/y", S2FileUtil.joinPaths("file:///home/user/x", "y"));
        assertEquals("file:///dir/dir2", S2FileUtil.joinPaths("file://dir", "dir2"));
        assertEquals("file:///root/dir", S2FileUtil.joinPaths("file://", "/root", "dir"));
        assertEquals("http://h/a", S2FileUtil.joinPaths("http:/h", "a"));
    }

    // 덮어쓰다 실패하면 기존 파일까지 지웠다.
    @Test
    void streamToFileKeepsTheOldFileWhenItFails() throws IOException {
        var target = Files.writeString(dir.resolve("keep.txt"), "original");
        var brokenStream = new java.io.InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("connection lost");
            }
        };
        assertThrows(S2RuntimeException.class, () -> S2FileUtil.streamToFile(brokenStream, target));
        assertThrows(S2RuntimeException.class, () -> S2FileUtil.streamToFile(
                new java.io.InputStreamReader(brokenStream, StandardCharsets.UTF_8), target));
        assertEquals("original", Files.readString(target));

        S2FileUtil.streamToFile(new java.io.StringReader("새 내용"), target);
        assertEquals("새 내용", Files.readString(target));
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count(), "no temporary file is left");
        }
    }

    // 임시 파일을 새 파일로 바꿔 넣어, 다른 사용자도 읽을 수 있는 권한이 됐다.
    @Test
    void tempFilesStayPrivate() throws IOException {
        for (var file : List.of(S2FileUtil.streamToTempFile(new java.io.ByteArrayInputStream(new byte[] { 1 })),
                S2FileUtil.streamToTempFile(new java.io.StringReader("x")))) {
            try {
                assertEquals(1, Files.size(file));
                if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
                    assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
                }
            } finally {
                Files.delete(file);
            }
        }
    }

    private static byte[] zip(Charset nameCharset, String... names) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out, nameCharset)) {
            for (var name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write('x');
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    // 윈도우 탐색기 등이 만든 ZIP 은 한글 이름을 CP949 로 넣어 풀 수 없었다.
    @Test
    void unzipReadsUtf8AndCp949Names() throws IOException {
        var names = new String[] { "한글 폴더/보고서.txt", "똠방각하.txt", "plain.txt" };
        for (var charset : List.of(Charset.forName("MS949"), StandardCharsets.UTF_8)) {
            var archive = zip(charset, names);
            var out = dir.resolve(charset.name());
            S2FileUtil.unzipFiles(new java.io.ByteArrayInputStream(archive), out);
            for (var name : names) {
                assertEquals("x", Files.readString(out.resolve(name)), charset + " " + name);
            }
            assertEquals("zip", S2FileUtil.detectExtension(archive));
            assertEquals("zip", S2FileUtil.detectExtension(Files.write(dir.resolve(charset + ".bin"), archive)));
        }
        // EFS 표시(UTF-8)가 있는 라틴 문자 이름이 CP949 로 잘못 읽히지 않는다
        S2FileUtil.unzipFiles(new java.io.ByteArrayInputStream(zip(StandardCharsets.UTF_8, "é.txt")), dir.resolve("latin"));
        assertTrue(Files.exists(dir.resolve("latin/é.txt")));
        // 밖으로 나가는 이름은 CP949 여도 막는다
        var slip = zip(Charset.forName("MS949"), "../한글.txt");
        assertThrows(S2RuntimeException.class,
                () -> S2FileUtil.unzipFiles(new java.io.ByteArrayInputStream(slip), dir.resolve("slip")));
    }

    // 기준 폴더가 루트 위를 가리키면 NullPointerException 이었다.
    @Test
    void resolveRemoteWithinRefusesABaseAboveTheRoot() {
        assertThrows(S2RuntimeException.class, () -> S2FileUtil.resolveRemoteWithin("/../a", "x.txt"));
        assertEquals("/a/x.txt", S2FileUtil.resolveRemoteWithin("/b/../a", "x.txt"));
    }

    // '?' 없이 '=' 가 든 경로를 통째로 쿼리로 읽어 '/' 까지 인코딩했다.
    @Test
    void aPathWithAnEqualsSignIsNotAQuery() {
        var page = Map.entry("page", "2");
        assertEquals("/list;jsessionid=1?page=2", S2QueryStringUtil.queryStringFromEntries("/list;jsessionid=1", page));
        assertEquals("list.do;jsessionid=1?page=2", S2QueryStringUtil.queryStringFromEntries("list.do;jsessionid=1", page));
        assertEquals("/tag/a=b/list?page=2#top", S2QueryStringUtil.queryStringFromEntries("/tag/a=b/list#top", page));
        assertEquals("https://h/a&b?page=2", S2QueryStringUtil.queryStringFromEntries("https://h/a&b", page));
        // 쿼리 문자열만 준 경우는 그대로
        assertEquals("a=%2Fx%2Fy&page=2", S2QueryStringUtil.queryStringFromEntries("a=/x/y", page));
        assertEquals("wrong=&x=y&page=2", S2QueryStringUtil.queryStringFromEntries("wrong&x=y", page));
    }

    // 접두어만 보아 다른 경로·다른 사이트로 읽히는 주소가 통과했다.
    @Test
    void imageSourcesCannotLeaveTheAllowedPrefix() {
        var files = S2HtmlSanitizer.editor("/files/");
        var root = S2HtmlSanitizer.editor("/");
        for (var src : List.of("/files/../logout", "/files/%2e%2E/logout", "/files/a/.%2e/../x", "/files/..\\logout",
                "/files/..?x", "/files/.\t./logout")) {
            assertEquals("", files.sanitize("<img src=\"" + src + "\">"), src);
        }
        for (var src : List.of("/\\evil.example/x", "/\t/evil.example/x", "/\n/evil.example/x", "//evil.example/x")) {
            assertEquals("", root.sanitize("<img src=\"" + src + "\">"), src);
        }
        for (var src : List.of("/files/a..b.png", "/files/...png", "/files/a.png?next=../x", "/files/한글 사진.png")) {
            assertEquals("<img src=\"" + src + "\">", files.sanitize("<img src=\"" + src + "\">"), src);
        }
    }

    // 결과 형식을 지정해도 원본 확장자로 먼저 저장해, ImageIO 가 못 쓰는 확장자(jfif)는 jpg 로도 바꾸지 못했다.
    @Test
    void jfifAndSixteenBitGrayBecomeJpeg() throws IOException {
        var photo = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        var jfif = dir.resolve("a.jfif");
        assertTrue(ImageIO.write(photo, "jpg", jfif.toFile()));
        assertEquals("jpg", S2ImageUtil.convertImage(jfif, null, null, true, null, null, "jpg", null, null, false)
                .getExtension());
        var small = S2ImageUtil.imageResize(jfif, 4, 4, true, null, "small.jfif", false);
        assertEquals(4, ImageIO.read(small.getFile().toFile()).getWidth());

        var gray = new BufferedImage(8, 8, BufferedImage.TYPE_USHORT_GRAY);
        for (int i = 0; i < 64; i++) {
            gray.getRaster().setSample(i % 8, i / 8, 0, 0x8000);
        }
        var png = dir.resolve("gray.png");
        assertTrue(ImageIO.write(gray, "png", png.toFile()));
        var jpg = S2ImageUtil.convertImage(png, null, null, true, null, null, "jpg", null, null, false);
        var level = ImageIO.read(jpg.getFile().toFile()).getRaster().getSample(4, 4, 0);
        assertEquals(128, level, 3, "the brightness is kept");
    }

    // 다 푼 뒤에 크기를 검사해, 작은 파일이 메모리를 수백 MB 쓰게 할 수 있었다.
    @Test
    void drawCoverChecksTheSizeBeforeDecoding() throws IOException {
        var out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_BYTE_GRAY), "png", out));
        var huge = java.nio.ByteBuffer.wrap(out.toByteArray());
        huge.putInt(16, 12_000).putInt(20, 12_000); // IHDR 의 너비·높이 (1억 4400만 픽셀)
        var crc = new java.util.zip.CRC32();
        crc.update(huge.array(), 12, 17);
        huge.putInt(29, (int) crc.getValue());

        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        var canvas = S2Canvas.create(10, 10, java.awt.Color.WHITE);
        canvas.drawCover(out.toByteArray(), 0, 0, 10, 10); // 클래스 읽기 등을 먼저 끝낸다
        var before = threads.getCurrentThreadAllocatedBytes();
        canvas.drawCover(huge.array(), 0, 0, 10, 10);
        var allocated = threads.getCurrentThreadAllocatedBytes() - before;
        assertTrue(allocated < 20_000_000, allocated + " bytes allocated");
    }

    // 픽셀 한도가 없어 큰 쪽을 기본 300dpi 로 바꾸면 메모리가 부족했다.
    @Test
    void hugePdfPagesAreRenderedWithinThePixelLimit() throws IOException {
        var pdf = new ByteArrayOutputStream();
        try (var document = new org.apache.pdfbox.pdmodel.PDDocument()) {
            document.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(14_400, 7_200)));
            document.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(72, 144)));
            document.save(pdf);
        }
        var file = dir.resolve("p.png");
        assertTrue(S2PdfUtil.pdfToImage(pdf.toByteArray(), 1, file, 300, "png"));
        try (var input = ImageIO.createImageInputStream(file.toFile())) {
            var reader = ImageIO.getImageReaders(input).next();
            reader.setInput(input);
            long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
            assertTrue(pixels <= S2ImageUtil.MAX_PIXELS && pixels > S2ImageUtil.MAX_PIXELS * 0.99, pixels + " pixels");
            assertEquals(2.0, (double) reader.getWidth(0) / reader.getHeight(0), 0.001);
        }
        try (var image = S2PdfUtil.pdfToImage(pdf.toByteArray(), 2, 300, "png", null)) {
            assertEquals(300, ImageIO.read(image).getWidth(), "ordinary pages keep the requested resolution");
        }
    }

    // 휴대폰 사진의 회전 정보(EXIF)를 무시해 옆으로 누운 채로 그렸다.
    @Test
    void drawCoverTurnsPhotosUpright() throws IOException {
        var photo = new BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB); // 왼쪽 빨강, 오른쪽 파랑
        for (int i = 0; i < 80 * 40; i++) {
            photo.setRGB(i % 80, i / 80, i % 80 < 40 ? 0xff0000 : 0x0000ff);
        }
        var out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(photo, "jpg", out));
        var jpeg = out.toByteArray();
        // 방향 6(시계 방향으로 90도 돌려 보기)을 적은 EXIF 조각을 SOI 바로 뒤에 넣는다
        var exif = java.nio.ByteBuffer.allocate(36).putShort((short) 0xffe1).putShort((short) 34).put("Exif".getBytes(StandardCharsets.US_ASCII))
                .putShort((short) 0).put("MM".getBytes(StandardCharsets.US_ASCII)).putShort((short) 42).putInt(8).putShort((short) 1)
                .putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) 6).putShort((short) 0).putInt(0).array();
        var rotated = new ByteArrayOutputStream();
        rotated.write(jpeg, 0, 2);
        rotated.write(exif);
        rotated.write(jpeg, 2, jpeg.length - 2);
        assertEquals(6, S2ImageUtil.exifOrientation(rotated.toByteArray()));

        var drawn = ImageIO.read(new java.io.ByteArrayInputStream(
                S2Canvas.create(40, 80, java.awt.Color.WHITE).drawCover(rotated.toByteArray(), 0, 0, 40, 80).toPng()));
        var top = new java.awt.Color(drawn.getRGB(20, 10));
        var bottom = new java.awt.Color(drawn.getRGB(20, 70));
        assertTrue(top.getRed() > 200 && top.getBlue() < 60, "top " + top);
        assertTrue(bottom.getBlue() > 200 && bottom.getRed() < 60, "bottom " + bottom);
    }

    /** 닫혔는지 기억하고, 정해 둔 예외를 읽거나 닫을 때 던지는 스트림 */
    private static final class Tracked extends java.io.InputStream {
        private final RuntimeException onRead;
        private final RuntimeException onClose;
        private boolean closed;

        Tracked(RuntimeException onRead, RuntimeException onClose) {
            this.onRead = onRead;
            this.onClose = onClose;
        }

        @Override
        public int read() {
            if (onRead != null) {
                throw onRead;
            }
            return -1;
        }

        @Override
        public void close() {
            closed = true;
            if (onClose != null) {
                throw onClose;
            }
        }
    }

    // 도중에 실패하면 아직 차례가 오지 않은 입력 스트림이 열린 채로 남았다
    @Test
    void zipFilesClosesEveryInputWhenOneFails() {
        var inputs = List.of(new Tracked(null, null), new Tracked(new IllegalStateException("broken"), null), new Tracked(null, null));
        var entries = new java.util.ArrayList<Map.Entry<String, java.io.InputStream>>();
        for (var input : inputs) {
            entries.add(Map.entry("f" + entries.size(), input));
        }
        assertThrows(IllegalStateException.class, () -> S2FileUtil.zipFiles(entries, new ByteArrayOutputStream()));
        assertTrue(inputs.stream().allMatch(input -> input.closed));
    }

    // 닫을 때 IOException 이 아닌 예외가 나면 그 뒤의 정리(임시 파일 삭제)가 빠졌다
    @Test
    void cleanupSurvivesARuntimeExceptionFromClose() throws IOException {
        var temp = Files.writeString(dir.resolve("held.tmp"), "x");
        new io.github.devers2.s2kit.file.S2ResourceInputStream(new Tracked(null, new IllegalStateException("close")), temp).close();
        assertTrue(Files.notExists(temp));
    }

    // 정렬 기준 값을 비교할 때마다 리플렉션으로 다시 읽었다
    @Test
    void listSortReadsEachKeyOnce() {
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var rows = new java.util.ArrayList<Map<String, Object>>();
        for (var i = 0; i < 200; i++) {
            var value = (i * 37) % 200;
            rows.add(new java.util.HashMap<>(Map.of("n", value)) {
                private static final long serialVersionUID = 1L;

                @Override
                public Object get(Object key) {
                    reads.incrementAndGet();
                    return super.get(key);
                }
            });
        }
        var sorted = S2CollectionUtil.listSort(rows, "n", "DESC");
        assertTrue(reads.get() <= 400, "reads " + reads.get());
        assertEquals(199, sorted.get(0).get("n"));
        assertEquals(0, sorted.get(199).get("n"));
    }

    // 큰 사진을 많이 줄일 때 낮은 해상도로 읽어도 결과 크기와 방향은 같아야 한다
    @Test
    void largeReductionsKeepTheExactSize() throws IOException {
        var source = dir.resolve("big.png");
        var picture = new BufferedImage(1001, 503, BufferedImage.TYPE_INT_RGB);
        for (var x = 0; x < 500; x++) {
            for (var y = 0; y < 503; y++) {
                picture.setRGB(x, y, 0xff0000);
            }
        }
        ImageIO.write(picture, "png", source.toFile());
        for (var size : new int[][] { { 77, 1000, 77, 39 }, { 333, 100, 199, 100 }, { 5000, 5000, 1001, 503 }, { 1, 1, 1, 1 } }) {
            try (var in = Files.newInputStream(source)) {
                var resized = S2ImageUtil.imageResize(in, size[0], size[1], true);
                assertEquals(size[2] + "x" + size[3], resized.getWidth() + "x" + resized.getHeight());
                if (size[2] > 10) {
                    assertTrue(new java.awt.Color(resized.getRGB(size[2] / 4, size[3] / 2)).getRed() > 200);
                    assertTrue(new java.awt.Color(resized.getRGB(size[2] * 3 / 4, size[3] / 2)).getRed() < 50);
                }
            }
            try (var in = Files.newInputStream(source)) {
                var stretched = S2ImageUtil.imageResize(in, 90, null, false);
                assertEquals("90x503", stretched.getWidth() + "x" + stretched.getHeight());
            }
        }
    }

    // 건너뛰어 읽은 그림을 그대로 쓰면 가는 줄무늬가 한 가지 색으로 뭉개진다
    @Test
    void halvingAnImageBlendsPixelsInsteadOfDroppingThem() throws IOException {
        var stripes = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        for (var x = 1; x < 400; x += 2) {
            for (var y = 0; y < 400; y++) {
                stripes.setRGB(x, y, 0xffffff);
            }
        }
        var png = new ByteArrayOutputStream();
        ImageIO.write(stripes, "png", png);
        var half = S2ImageUtil.imageResize(new ByteArrayInputStream(png.toByteArray()), 200, 200, true);
        for (var x = 10; x < 190; x++) {
            var red = new java.awt.Color(half.getRGB(x, 100)).getRed();
            assertTrue(red > 100 && red < 156, "x=" + x + " red=" + red);
        }
    }

    // 값에 든 '?' 를 주소와 쿼리의 경계로 읽었다
    @Test
    void aQuestionMarkInAValueIsNotASeparator() {
        assertEquals("1", S2QueryStringUtil.getQueryStringParameter("a=1&b=why?", "a"));
        assertEquals("why?", S2QueryStringUtil.getQueryStringParameter("a=1&b=why?", "b"));
        assertEquals("2", S2QueryStringUtil.getQueryStringParameter("/list;jsessionid=1?a=2", "a"));
        assertEquals("a=1&b=why%3F&c=3", S2QueryStringUtil.queryStringFromEntries("a=1&b=why?", Map.entry("c", "3")));
    }
}
