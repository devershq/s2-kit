package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import io.github.devers2.s2util.exception.S2RuntimeException;

/** sanitizeToFit — 이미 작고 바로 선 JPEG·PNG 는 다시 압축하지 않고 메타데이터만 뗀다. 그 밖에는 다시 저장(불투명하면 JPEG). */
class S2ImageSanitizeTest {

    /** 잡음 그림 — 압축 데이터 안에 0xFF(채움 바이트)가 많이 생겨 스캔 구간 처리를 함께 시험한다 */
    private static BufferedImage noise(int width, int height, int type) {
        var image = new BufferedImage(width, height, type);
        var random = new Random(7);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, type == BufferedImage.TYPE_INT_ARGB ? random.nextInt() : random.nextInt() | 0xFF000000);
            }
        }
        return image;
    }

    private static byte[] write(BufferedImage image, String format) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    /** SOI 바로 뒤에 조각(표시 + 내용)을 끼운다 */
    private static byte[] insertJpegSegment(byte[] jpeg, int marker, String payload) {
        byte[] data = payload.getBytes(StandardCharsets.ISO_8859_1);
        int length = data.length + 2;
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(new byte[] { (byte) 0xFF, (byte) marker, (byte) (length >> 8), (byte) length }, 0, 4);
        out.write(data, 0, data.length);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /** IHDR 바로 뒤(33바이트 위치)에 PNG 조각을 끼운다 */
    private static byte[] insertPngChunk(byte[] png, String type, String text) {
        byte[] data = text.getBytes(StandardCharsets.ISO_8859_1);
        byte[] head = type.getBytes(StandardCharsets.US_ASCII);
        var crc = new CRC32();
        crc.update(head);
        crc.update(data);
        var out = new ByteArrayOutputStream();
        out.write(png, 0, 33);
        out.write(new byte[] { 0, 0, (byte) (data.length >> 8), (byte) data.length }, 0, 4);
        out.write(head, 0, 4);
        out.write(data, 0, data.length);
        long c = crc.getValue();
        out.write(new byte[] { (byte) (c >> 24), (byte) (c >> 16), (byte) (c >> 8), (byte) c }, 0, 4);
        out.write(png, 33, png.length - 33);
        return out.toByteArray();
    }

    private static byte[] concat(byte[] a, String tail) {
        byte[] b = tail.getBytes(StandardCharsets.ISO_8859_1);
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static boolean contains(byte[] data, String text) {
        return new String(data, StandardCharsets.ISO_8859_1).contains(text);
    }

    /** 세 성분의 이름(프레임과 스캔에 적힘)을 바꾼 JPEG */
    private static byte[] renameComponents(byte[] jpeg, String names) {
        byte[] out = jpeg.clone();
        int at = 2;
        while (true) {
            int marker = out[at + 1] & 0xFF;
            for (int i = 0; i < 3; i++) {
                if (marker >= 0xC0 && marker <= 0xC2) {
                    out[at + 10 + 3 * i] = (byte) names.charAt(i);
                } else if (marker == 0xDA) {
                    out[at + 5 + 2 * i] = (byte) names.charAt(i);
                }
            }
            if (marker == 0xDA) {
                return out;
            }
            at += 2 + ((out[at + 2] & 0xFF) << 8 | out[at + 3] & 0xFF);
        }
    }

    /** RGB 값을 그대로, 색 성분을 줄이지 않고(4:4:4) 저장한 한 가지 색 JPEG. JFIF·Adobe 표시가 없다 */
    private static byte[] rgbJpeg() throws Exception {
        var image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(new Color(150, 110, 140));
        graphics.fillRect(0, 0, 64, 48);
        graphics.dispose();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var out = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(image.getRaster(), null, null), null); // 래스터는 색을 바꾸지 않고 쓴다
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static Color color(byte[] image) throws Exception {
        return new Color(ImageIO.read(new ByteArrayInputStream(image)).getRGB(20, 20));
    }

    @Test
    void 작은_JPEG_는_다시_압축하지_않고_EXIF_주석_꼬리만_뗀다() throws Exception {
        byte[] plain = write(noise(300, 200, BufferedImage.TYPE_INT_RGB), "jpg");
        byte[] dirty = insertJpegSegment(plain, 0xE1, "Exif\0\0GPS-LOCATION-37.5,127.0");
        dirty = insertJpegSegment(dirty, 0xFE, "SECRET-COMMENT");
        dirty = insertJpegSegment(dirty, 0xE2, "NOT-ICC-DATA");
        dirty = concat(dirty, "HIDDEN-AFTER-EOI");

        byte[] clean = S2ImageUtil.sanitizeToFit(dirty, 2048, 2048);
        // 그림 데이터는 손대지 않았으므로 메타데이터를 끼우기 전 JPEG 와 같다
        assertArrayEquals(plain, clean);
        assertFalse(contains(clean, "GPS-LOCATION"));
        assertFalse(contains(clean, "HIDDEN-AFTER-EOI"));
        // 꼬리 데이터가 없어도(파일이 EOI 로 끝남) 그대로 무손실
        assertArrayEquals(plain, S2ImageUtil.sanitizeToFit(plain, 2048, 2048));
    }

    @Test
    void JPEG_의_ICC_색_정보는_남긴다() throws Exception {
        byte[] plain = write(noise(50, 40, BufferedImage.TYPE_INT_RGB), "jpg");
        byte[] withIcc = insertJpegSegment(plain, 0xE2, "ICC_PROFILE\0\1\1fake-profile");
        assertArrayEquals(withIcc, S2ImageUtil.sanitizeToFit(withIcc, 2048, 2048));
    }

    // 크롬(libjpeg)도 Adobe 표시가 없고 성분 이름이 1·2·3 이면 YCbCr 로 읽는다 — 표시를 떼면 어디서나 색이 바뀐다
    @Test
    void RGB_로_저장한_JPEG_도_색이_바뀌지_않는다() throws Exception {
        byte[] photo = insertJpegSegment(renameComponents(rgbJpeg(), "\1\2\3"), 0xEE, "Adobe\0\144\0\0\0\0\0SECRET-IN-ADOBE");
        assertEquals(150, color(photo).getRed(), 3, "Adobe 표시대로 RGB 로 읽음");

        for (byte[] clean : List.of(S2ImageUtil.sanitizeToFit(photo, 2048, 2048), S2ImageUtil.stripMetadata(photo))) {
            assertEquals(color(photo), color(clean));
            assertTrue(contains(clean, "Adobe"));
            assertFalse(contains(clean, "SECRET-IN-ADOBE"), "색 방식이 적힌 앞 12바이트만 남긴다");
        }
        byte[] other = insertJpegSegment(renameComponents(rgbJpeg(), "RGB"), 0xEE, "Other-APP14-DATA");
        assertFalse(contains(S2ImageUtil.stripMetadata(other), "APP14-DATA"), "Adobe 가 아닌 APP14 는 뺀다");
    }

    // Java 는 JFIF·EXIF·Adobe 표시가 모두 없고 성분 이름이 낯설면 4:4:4 사진을 RGB 로 짐작한다
    @Test
    void EXIF_로만_색_방식을_아는_JPEG_도_색이_바뀌지_않는다() throws Exception {
        for (String names : List.of("\0\1\2", "\1\"#", "\1\2\3", "RGB")) {
            byte[] photo = insertJpegSegment(renameComponents(rgbJpeg(), names), 0xE1, "Exif\0\0GPS-LOCATION");
            byte[] clean = S2ImageUtil.stripMetadata(photo);
            assertFalse(contains(clean, "GPS-LOCATION"));
            assertEquals(color(photo), color(clean));
            assertEquals(color(photo).getRed(), color(S2ImageUtil.sanitizeToFit(clean, 32, 32)).getRed(), 3, "정리한 사진으로 만든 썸네일");
            assertArrayEquals(clean, S2ImageUtil.sanitizeToFit(photo, 2048, 2048));
        }
    }

    @Test
    void 메타데이터만_떼면_풀어서_정리한_것과_바이트까지_같다() throws Exception {
        byte[] jpeg = write(noise(300, 200, BufferedImage.TYPE_INT_RGB), "jpg");
        byte[] png = write(noise(120, 80, BufferedImage.TYPE_INT_ARGB), "png");
        byte[] dirtyJpeg = concat(insertJpegSegment(insertJpegSegment(jpeg, 0xE2, "ICC_PROFILE\0\1\1fake-profile"), 0xE1,
                "Exif\0\0GPS-LOCATION-37.5,127.0"), "HIDDEN-AFTER-EOI");
        byte[] dirtyPng = concat(insertPngChunk(png, "tEXt", "Comment\0GPS-LOCATION"), "HIDDEN");
        for (byte[] image : List.of(jpeg, png, dirtyJpeg, dirtyPng)) {
            byte[] before = image.clone();
            byte[] clean = S2ImageUtil.stripMetadata(image);
            assertArrayEquals(S2ImageUtil.sanitizeToFit(image, 2048, 2048), clean);
            assertNotSame(image, clean);
            assertArrayEquals(before, image, "받은 배열은 그대로");
            assertFalse(contains(clean, "GPS-LOCATION") || contains(clean, "HIDDEN"));
        }
    }

    @Test
    void 메타데이터만_떼어서는_안_되는_사진은_null_이다() throws Exception {
        byte[] jpeg = write(noise(30, 20, BufferedImage.TYPE_INT_RGB), "jpg");
        byte[] png = write(noise(30, 20, BufferedImage.TYPE_INT_RGB), "png");
        byte[] lying = insertJpegSegment(jpeg, 0xE1, "Exif\0\0MM\0*\0\0\0\b\0\1\1\22\0\3\0\0\0\1\0\6\0\0\0\0\0\0");
        assertNull(S2ImageUtil.stripMetadata(lying), "돌려야 하는 사진");
        for (String format : List.of("gif", "bmp")) {
            assertNull(S2ImageUtil.stripMetadata(write(noise(30, 20, BufferedImage.TYPE_INT_RGB), format)), format);
        }
        for (int length : new int[] { 0, 1, 3, 9, 300, jpeg.length - 1 }) {
            assertNull(S2ImageUtil.stripMetadata(java.util.Arrays.copyOf(jpeg, length)), "끊긴 JPEG " + length);
        }
        for (int length : new int[] { 7, 8, 40, png.length - 1 }) {
            assertNull(S2ImageUtil.stripMetadata(java.util.Arrays.copyOf(png, length)), "끊긴 PNG " + length);
        }
        assertNull(S2ImageUtil.stripMetadata("<svg></svg>".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void 작은_PNG_는_무손실로_글_조각과_꼬리만_뗀다() throws Exception {
        byte[] plain = write(noise(120, 80, BufferedImage.TYPE_INT_ARGB), "png");
        byte[] dirty = concat(insertPngChunk(plain, "tEXt", "Comment\0GPS-LOCATION"), "HIDDEN");
        byte[] clean = S2ImageUtil.sanitizeToFit(dirty, 2048, 2048);
        assertArrayEquals(plain, clean);
    }

    @Test
    void 줄여야_하면_불투명은_JPEG_투명은_PNG_로_저장한다() throws Exception {
        byte[] opaque = S2ImageUtil.sanitizeToFit(write(noise(400, 200, BufferedImage.TYPE_INT_RGB), "png"), 100, 100);
        assertTrue((opaque[0] & 0xFF) == 0xFF && (opaque[1] & 0xFF) == 0xD8, "JPEG");
        BufferedImage read = ImageIO.read(new ByteArrayInputStream(opaque));
        assertEquals(100, read.getWidth());
        assertEquals(50, read.getHeight());

        byte[] transparent = S2ImageUtil.sanitizeToFit(write(noise(400, 200, BufferedImage.TYPE_INT_ARGB), "png"), 100, 100);
        assertEquals((byte) 0x89, transparent[0], "PNG");
    }

    /** 투명 채널은 있지만 모두 불투명한 잡음 그림 (화면 캡처·편집기에서 저장한 사진이 흔히 이렇다) */
    private static BufferedImage opaqueWithAlpha(int width, int height) {
        var image = noise(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, image.getRGB(x, y) | 0xFF000000);
            }
        }
        return image;
    }

    @Test
    void 투명_채널이_있어도_모두_불투명하면_JPEG_로_저장한다() throws Exception {
        byte[] png = write(opaqueWithAlpha(800, 600), "png");
        assertTrue(ImageIO.read(new ByteArrayInputStream(png)).getColorModel().hasAlpha(), "투명 채널이 있는 PNG");

        assertEquals((byte) 0xFF, S2ImageUtil.sanitizeToFit(png, 100, 100)[0], "줄일 때 JPEG");
        byte[] heavy = S2ImageUtil.sanitizeToFit(png, 2048, 2048, 100_000);
        assertEquals((byte) 0xFF, heavy[0], "바이트 기준을 넘을 때 JPEG");
        assertTrue(heavy.length < png.length);
        for (byte[] image : S2ImageUtil.sanitizeToFit(png, List.of(700, 300, 100), Long.MAX_VALUE).values()) {
            assertEquals((byte) 0xFF, image[0], "여러 크기도 모두 JPEG");
        }
        // 다시 저장할 필요가 없으면 지금처럼 무손실
        assertArrayEquals(png, S2ImageUtil.sanitizeToFit(png, 2048, 2048));
    }

    @Test
    void 한_픽셀이라도_비치면_PNG_로_저장한다() throws Exception {
        var image = opaqueWithAlpha(300, 200);
        image.setRGB(299, 199, 0xFE336699); // 마지막 픽셀만 아주 조금 비침
        byte[] same = S2ImageUtil.sanitizeToFit(write(image, "png"), 2048, 2048, 1);
        assertEquals((byte) 0x89, same[0], "PNG");
        assertEquals(0xFE336699, ImageIO.read(new ByteArrayInputStream(same)).getRGB(299, 199));

        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 40; x++) {
                image.setRGB(x, y, 0);
            }
        }
        assertEquals((byte) 0x89, S2ImageUtil.sanitizeToFit(write(image, "png"), 100, 100)[0], "PNG");
    }

    @Test
    void 색상표에_투명색이_있어도_쓰지_않으면_JPEG_로_저장한다() throws Exception {
        byte[] shade = new byte[256];
        for (int i = 0; i < 256; i++) {
            shade[i] = (byte) i;
        }
        var palette = new IndexColorModel(8, 256, shade, shade, shade, 0); // 0번 색이 투명
        var image = new BufferedImage(400, 300, BufferedImage.TYPE_BYTE_INDEXED, palette);
        var random = new Random(7);
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 400; x++) {
                image.getRaster().setSample(x, y, 0, 1 + random.nextInt(255));
            }
        }
        assertTrue(ImageIO.read(new ByteArrayInputStream(write(image, "png"))).getColorModel().hasAlpha(), "투명색이 있는 PNG");
        assertEquals((byte) 0xFF, S2ImageUtil.sanitizeToFit(write(image, "png"), 2048, 2048, 1)[0], "JPEG");

        image.getRaster().setSample(399, 299, 0, 0);
        assertEquals((byte) 0x89, S2ImageUtil.sanitizeToFit(write(image, "png"), 2048, 2048, 1)[0], "투명색을 쓰면 PNG");
    }

    // Java 는 투명도가 있는 회색 그림을 그릴 때 밝게 바꾼다(128 → 188)
    @Test
    void 투명_채널이_있는_회색_사진도_밝기를_지켜_JPEG_로_저장한다() throws Exception {
        for (int type : new int[] { DataBuffer.TYPE_BYTE, DataBuffer.TYPE_USHORT }) {
            int full = type == DataBuffer.TYPE_BYTE ? 255 : 65_535;
            var model = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_GRAY), true, false, Transparency.TRANSLUCENT, type);
            var image = new BufferedImage(model, model.createCompatibleWritableRaster(600, 400), false, null);
            var random = new Random(7);
            for (int y = 0; y < 400; y++) {
                for (int x = 0; x < 600; x++) {
                    int gray = 108 + random.nextInt(41); // 평균 128
                    image.getRaster().setPixel(x, y, new int[] { gray * (full / 255), full });
                }
            }
            byte[] png = write(image, "png");
            for (int side : new int[] { 2048, 300 }) { // 크기 그대로 다시 저장, 줄여서 저장
                byte[] jpeg = S2ImageUtil.sanitizeToFit(png, side, side, 1);
                assertEquals((byte) 0xFF, jpeg[0], "JPEG");
                var read = ImageIO.read(new ByteArrayInputStream(jpeg));
                long sum = 0;
                for (int y = 0; y < read.getHeight(); y++) {
                    for (int x = 0; x < read.getWidth(); x++) {
                        sum += read.getRaster().getSample(x, y, 0);
                    }
                }
                assertEquals(128, (double) sum / (read.getWidth() * read.getHeight()), 1.5, "회색 밝기");
            }
        }
    }

    @Test
    void JPEG_PNG_가_아니면_작아도_다시_저장한다() throws Exception {
        byte[] bmp = write(noise(30, 20, BufferedImage.TYPE_INT_RGB), "bmp");
        byte[] clean = S2ImageUtil.sanitizeToFit(bmp, 2048, 2048);
        assertTrue((clean[0] & 0xFF) == 0xFF && (clean[1] & 0xFF) == 0xD8, "불투명한 BMP 는 JPEG 로");
    }

    @Test
    void 바이트_기준을_넘으면_크기_안이라도_다시_저장한다() throws Exception {
        // 사진 같은 내용의 PNG 는 크다 — 불투명하므로 JPEG 로 다시 저장되어 작아진다
        byte[] png = write(noise(800, 600, BufferedImage.TYPE_INT_RGB), "png");
        byte[] clean = S2ImageUtil.sanitizeToFit(png, 2048, 2048, 100_000);
        assertTrue((clean[0] & 0xFF) == 0xFF && (clean[1] & 0xFF) == 0xD8, "JPEG");
        assertTrue(clean.length < png.length);
        // 기준 안이면 지금처럼 무손실
        assertArrayEquals(png, S2ImageUtil.sanitizeToFit(png, 2048, 2048, png.length));
    }

    @Test
    void 다시_저장해도_작아지지_않으면_메타데이터만_뗀_원본을_쓴다() throws Exception {
        // 투명 PNG 는 다시 저장해도 PNG — 잡음은 더 줄지 않으므로 원본(정리본)을 쓴다
        byte[] plain = write(noise(300, 200, BufferedImage.TYPE_INT_ARGB), "png");
        byte[] dirty = insertPngChunk(plain, "tEXt", "Comment\0GPS-LOCATION");
        byte[] clean = S2ImageUtil.sanitizeToFit(dirty, 2048, 2048, 1);
        assertTrue(clean.length <= plain.length);
        assertFalse(contains(clean, "GPS-LOCATION"));
    }

    @Test
    void 낮은_품질로_저장된_JPEG_은_머리글만_보고_다시_저장하지_않는다() throws Exception {
        byte[] own = S2ImageUtil.reencodeToFit(write(noise(320, 240, BufferedImage.TYPE_INT_RGB), "jpg"), 320, 240);
        // 우리가 저장한 JPEG 의 값이 상수와 같아야 1.25 × 비율³ = 1 이 되는 비율(0.9283)에서 판단이 갈린다
        assertTrue(S2ImageUtil.isCompactJpeg(own, 0.928));
        assertFalse(S2ImageUtil.isCompactJpeg(own, 0.930));

        byte[] low = write(noise(320, 240, BufferedImage.TYPE_INT_RGB), "jpg"); // ImageIO 기본 품질 0.75
        byte[] gray = write(noise(320, 240, BufferedImage.TYPE_BYTE_GRAY), "jpg");
        assertTrue(S2ImageUtil.isCompactJpeg(low, 1.2));
        assertTrue(S2ImageUtil.isCompactJpeg(gray, 1.2));
        assertFalse(S2ImageUtil.isCompactJpeg(low, 1.5));
        assertArrayEquals(low, S2ImageUtil.sanitizeToFit(insertJpegSegment(low, 0xFE, "GPS-LOCATION"), 2048, 2048, 1));

        int frame = 2;
        while ((low[frame + 1] & 0xFF) != 0xC0) {
            frame += 2 + ((low[frame + 2] & 0xFF) << 8 | low[frame + 3] & 0xFF);
        }
        assertEquals(0x22, low[frame + 11]);
        low[frame + 11] = 0x11; // 색을 줄이지 않고 저장한 사진은 다시 저장하면 더 작아진다
        assertFalse(S2ImageUtil.isCompactJpeg(low, 1.2));
        for (int length = 0; length < 700; length++) { // 끊긴 머리글
            assertFalse(S2ImageUtil.isCompactJpeg(java.util.Arrays.copyOf(own, length), 1.2));
        }
    }

    @Test
    void 여러_크기를_한_번에_만들면_따로_만든_것과_같다() throws Exception {
        byte[] photo = insertJpegSegment(write(noise(1201, 800, BufferedImage.TYPE_INT_RGB), "jpg"), 0xFE, "SECRET-COMMENT");
        // 2048: 무손실로 둠, 1000: 다시 저장
        for (int largest : new int[] { 2048, 1000 }) {
            var sizes = S2ImageUtil.sanitizeToFit(photo, List.of(300, largest, 640), Long.MAX_VALUE);
            assertEquals(List.of(largest, 640, 300), List.copyOf(sizes.keySet()), "큰 것부터");
            assertArrayEquals(S2ImageUtil.sanitizeToFit(photo, largest, largest), sizes.get(largest));
            for (int side : new int[] { 640, 300 }) {
                var alone = ImageIO.read(new ByteArrayInputStream(S2ImageUtil.resizeToFit(sizes.get(largest), side, side)));
                var made = ImageIO.read(new ByteArrayInputStream(sizes.get(side)));
                assertEquals(side, made.getWidth());
                assertEquals(alone.getHeight(), made.getHeight());
                assertEquals((byte) 0xFF, sizes.get(side)[0], "JPEG");
                assertFalse(contains(sizes.get(side), "SECRET-COMMENT"));
            }
        }
    }

    @Test
    void 사진이_이미_작으면_위_크기와_같은_배열이다() throws Exception {
        byte[] photo = write(noise(700, 500, BufferedImage.TYPE_INT_RGB), "jpg");
        var sizes = S2ImageUtil.sanitizeToFit(photo, List.of(2048, 1440, 640), Long.MAX_VALUE);
        assertSame(sizes.get(2048), sizes.get(1440));
        assertNotSame(sizes.get(1440), sizes.get(640));
    }

    @Test
    void 여러_크기도_바로_세우고_형식을_맞춘다() throws Exception {
        // 옆으로 누워 저장된 세로 사진(EXIF 방향 6)
        byte[] lying = insertJpegSegment(write(noise(900, 600, BufferedImage.TYPE_INT_RGB), "jpg"), 0xE1,
                "Exif\0\0MM\0*\0\0\0\b\0\1\1\22\0\3\0\0\0\1\0\6\0\0\0\0\0\0");
        for (byte[] image : S2ImageUtil.sanitizeToFit(lying, List.of(2048, 300), Long.MAX_VALUE).values()) {
            var upright = ImageIO.read(new ByteArrayInputStream(image));
            assertEquals(upright.getHeight() * 2, upright.getWidth() * 3);
        }

        // 다시 저장해도 작아지지 않아 PNG 원본을 두면 작은 크기도 PNG
        byte[] transparent = write(noise(300, 200, BufferedImage.TYPE_INT_ARGB), "png");
        var sizes = S2ImageUtil.sanitizeToFit(transparent, List.of(2048, 100), 1);
        assertEquals((byte) 0x89, sizes.get(2048)[0]);
        assertEquals((byte) 0x89, sizes.get(100)[0]);
        assertTrue(ImageIO.read(new ByteArrayInputStream(sizes.get(100))).getColorModel().hasAlpha());
    }

    @Test
    void 크기가_없거나_잘못되면_거절한다() throws Exception {
        byte[] photo = write(noise(30, 20, BufferedImage.TYPE_INT_RGB), "jpg");
        assertThrows(IllegalArgumentException.class, () -> S2ImageUtil.sanitizeToFit(photo, List.of(), 1));
        assertThrows(IllegalArgumentException.class, () -> S2ImageUtil.sanitizeToFit(photo, List.of(100, 0), 1));
        assertThrows(IllegalArgumentException.class, () -> S2ImageUtil.sanitizeToFit(photo, List.of(100), 0));
    }

    @Test
    void 그림_데이터가_깨졌으면_거절한다() throws Exception {
        byte[] plain = write(noise(300, 200, BufferedImage.TYPE_INT_RGB), "png");
        byte[] broken = java.util.Arrays.copyOf(plain, plain.length / 2);
        assertThrows(S2RuntimeException.class, () -> S2ImageUtil.sanitizeToFit(broken, 2048, 2048));
    }
}
