package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.management.ManagementFactory;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Shrinking while reading: quality, memory, every pixel layout, and pictures that do not arrive line by line.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 읽으면서 줄이기: 화질, 메모리, 픽셀 형식별 색, 한 줄씩 오지 않는 그림을 확인합니다.
 */
class S2ImageShrinkerTest {

    private static final Color[] QUARTERS = { new Color(200, 30, 30), new Color(30, 160, 60), new Color(40, 60, 200), new Color(230, 230, 220) };

    /** 네 귀퉁이 색이 다른 그림 */
    private static BufferedImage quarters(BufferedImage image) {
        var graphics = image.createGraphics();
        int w = image.getWidth() / 2;
        int h = image.getHeight() / 2;
        for (int i = 0; i < 4; i++) {
            graphics.setColor(QUARTERS[i]);
            graphics.fillRect(i % 2 * w, i / 2 * h, w + 1, h + 1);
        }
        graphics.dispose();
        return image;
    }

    private static BufferedImage image(int colorSpace, boolean alpha, int transferType) {
        ColorModel model = new ComponentColorModel(ColorSpace.getInstance(colorSpace), alpha, false,
                alpha ? ColorModel.TRANSLUCENT : ColorModel.OPAQUE, transferType);
        return new BufferedImage(model, model.createCompatibleWritableRaster(300, 200), false, null);
    }

    private static byte[] write(BufferedImage image, String format, boolean progressive) throws IOException {
        var writer = ImageIO.getImageWritersByFormatName(format).next();
        var out = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(out)) {
            var param = writer.getDefaultWriteParam();
            if (progressive) {
                param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            }
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static BufferedImage shrink(byte[] image, int width, int height) throws IOException {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(image))) {
            var reader = ImageIO.getImageReaders(input).next();
            try {
                reader.setInput(input, true, true);
                return S2ImageShrinker.read(reader, image, width, height);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage read(byte[] image) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(image));
    }

    private static int red(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >> 16 & 0xFF;
    }

    @Test
    void everyPixelLayoutKeepsItsColors() throws IOException {
        var rgb = ColorSpace.CS_sRGB;
        var gray = ColorSpace.CS_GRAY;
        var sources = new BufferedImage[] {
                new BufferedImage(300, 200, BufferedImage.TYPE_3BYTE_BGR), new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB),
                new BufferedImage(300, 200, BufferedImage.TYPE_BYTE_GRAY), new BufferedImage(300, 200, BufferedImage.TYPE_USHORT_GRAY),
                new BufferedImage(300, 200, BufferedImage.TYPE_BYTE_INDEXED), new BufferedImage(300, 200, BufferedImage.TYPE_BYTE_BINARY),
                image(rgb, false, DataBuffer.TYPE_USHORT), image(rgb, true, DataBuffer.TYPE_USHORT), image(gray, true, DataBuffer.TYPE_BYTE),
                image(gray, true, DataBuffer.TYPE_USHORT) };
        for (var source : sources) {
            var png = write(quarters(source), "png", false);
            var shrunk = shrink(png, 90, 70);
            assertNotNull(shrunk, source.toString());
            assertEquals("90x70", shrunk.getWidth() + "x" + shrunk.getHeight());
            assertEquals(source.getColorModel().hasAlpha(), shrunk.getColorModel().hasAlpha());
            // 전체를 풀어 그린 색과 비교한다
            var decoded = read(png);
            var full = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB);
            full.createGraphics().drawImage(decoded, 0, 0, null);
            for (int[] at : new int[][] { { 20, 15 }, { 70, 15 }, { 20, 55 }, { 70, 55 } }) {
                int x = at[0] * 300 / 90;
                int y = at[1] * 200 / 70;
                var expected = new Color(full.getRGB(x, y), true);
                if (decoded.getColorModel().getColorSpace().getType() == ColorSpace.TYPE_GRAY) {
                    // drawImage 는 투명도가 있는 회색을 밝게 바꾸므로 파일에 저장된 값과 비교한다
                    int value = decoded.getRaster().getSample(x, y, 0) >> decoded.getSampleModel().getSampleSize(0) - 8;
                    expected = new Color(value, value, value);
                }
                var actual = new Color(shrunk.getRGB(at[0], at[1]), true);
                assertTrue(Math.abs(expected.getRed() - actual.getRed()) <= 2 && Math.abs(expected.getGreen() - actual.getGreen()) <= 2
                        && Math.abs(expected.getBlue() - actual.getBlue()) <= 2 && expected.getAlpha() == actual.getAlpha(),
                        source + " " + expected + " " + actual);
            }
        }
    }

    // Java 는 투명도가 있는 회색 그림을 그릴 때 밝게 바꾼다(128 → 188)
    @Test
    void grayWithAlphaKeepsItsBrightness() throws IOException {
        for (int type : new int[] { DataBuffer.TYPE_BYTE, DataBuffer.TYPE_USHORT }) {
            var source = image(ColorSpace.CS_GRAY, true, type);
            int max = type == DataBuffer.TYPE_BYTE ? 255 : 65_535;
            for (int i = 0; i < 300 * 200; i++) {
                source.getRaster().setPixel(i % 300, i / 300, new int[] { max / 255 * 128, max });
            }
            var png = write(source, "png", false);
            for (int size : new int[] { 300, 250, 150 }) { // 그대로, 줄임, 정확히 반
                assertEquals(128, red(S2ImageUtil.imageResize(new ByteArrayInputStream(png), size, size, true), 50, 50));
                assertEquals(128, red(S2ImageUtil.scaleToFit(source, 200, 200), 50, 50));
                assertEquals(128, read(S2ImageUtil.reencodeToFit(png, size, size)).getRaster().getSample(50, 50, 0) >> (size == 300 && max > 255 ? 8 : 0));
            }
        }
    }

    // 픽셀을 건너뛰어 읽으면 1픽셀 줄무늬가 검은색이나 흰색 한 가지로 뭉개진다
    @ParameterizedTest
    @ValueSource(ints = { 200, 125, 100, 50 })
    void thinLinesAreBlendedNotDropped(int size) throws IOException {
        var stripes = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        for (int x = 1; x < 400; x += 2) {
            for (int y = 0; y < 400; y++) {
                stripes.setRGB(x, y, 0xffffff);
            }
        }
        var png = write(stripes, "png", false);
        for (var result : new BufferedImage[] { read(S2ImageUtil.resizeToFit(png, size, size)), read(S2ImageUtil.reencodeToFit(png, size, size)),
                read(S2ImageUtil.sanitizeToFit(png, size, size)), S2ImageUtil.imageResize(new ByteArrayInputStream(png), size, size, true) }) {
            for (int x = 5; x < size - 5; x++) {
                assertEquals(127, red(result, x, size / 2), 12, "x=" + x);
            }
        }
    }

    // 한 줄씩 받을 수 없는 형식도 화질은 같아야 한다
    @Test
    void otherFormatsBlendThinLinesToo() throws IOException {
        var stripes = new BufferedImage(400, 300, BufferedImage.TYPE_3BYTE_BGR);
        for (int x = 1; x < 400; x += 2) {
            for (int y = 0; y < 300; y++) {
                stripes.setRGB(x, y, 0xffffff);
            }
        }
        for (var image : new byte[][] { write(stripes, "png", true), write(stripes, "bmp", false), write(stripes, "gif", false) }) {
            for (int size : new int[] { 200, 125, 50 }) {
                for (var result : new BufferedImage[] { read(S2ImageUtil.resizeToFit(image, size, size)),
                        S2ImageUtil.imageResize(new ByteArrayInputStream(image), size, 300, false) }) {
                    for (int x = 5; x < size - 5; x++) {
                        assertEquals(127, red(result, x, result.getHeight() / 2), 12, "x=" + x);
                    }
                }
            }
        }
    }

    // 이미 푼 그림은 원본 픽셀 16개만 섞어 줄여, 반보다 작게 줄이면 가는 선이 빠졌다
    @Test
    void decodedImagesBlendThinLinesToo() {
        for (int type : new int[] { BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_ARGB_PRE, BufferedImage.TYPE_3BYTE_BGR,
                BufferedImage.TYPE_4BYTE_ABGR, BufferedImage.TYPE_USHORT_565_RGB, BufferedImage.TYPE_BYTE_GRAY, BufferedImage.TYPE_USHORT_GRAY,
                BufferedImage.TYPE_BYTE_BINARY, BufferedImage.TYPE_BYTE_INDEXED }) {
            var stripes = new BufferedImage(420, 310, type);
            for (int x = 0; x < 420; x++) {
                for (int y = 0; y < 310; y++) {
                    stripes.setRGB(x, y, x % 2 == 0 ? 0xff000000 : 0xffffffff);
                }
            }
            for (var image : new BufferedImage[] { stripes, stripes.getSubimage(10, 5, 400, 300) }) { // 부분 그림은 원본과 픽셀을 함께 쓴다
                for (int size : new int[] { 200, 125, 50 }) {
                    var small = S2ImageUtil.scaleToFit(image, size, size);
                    assertEquals(size, small.getWidth());
                    assertEquals(image.getColorModel().hasAlpha(), small.getColorModel().hasAlpha());
                    for (int x = 5; x < size - 5; x++) {
                        var color = new Color(small.getRGB(x, small.getHeight() / 2), true);
                        assertEquals(127, color.getRed(), 12, "type " + type + " x=" + x);
                        assertEquals(255, color.getAlpha());
                    }
                }
            }
            assertSame(stripes, S2ImageUtil.scaleToFit(stripes, 420, 420));
        }
        // 그림보다 줄 버퍼가 더 커지는 넓고 낮은 그림
        assertEquals("2000x1", size(S2ImageUtil.scaleToFit(new BufferedImage(20_000, 10, BufferedImage.TYPE_INT_RGB), 2000, 2000)));
    }

    // 여러 장을 동시에 줄여도 서버 메모리가 모자라지 않게, 원본을 통째로 풀지 않는다
    @Test
    void largePhotosAreNotDecodedWhole() throws IOException {
        var jpeg = write(quarters(new BufferedImage(4000, 3000, BufferedImage.TYPE_3BYTE_BGR)), "jpg", false);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        S2ImageUtil.resizeToFit(jpeg, 500, 500);
        long before = threads.getThreadAllocatedBytes(Thread.currentThread().getId());
        var small = S2ImageUtil.resizeToFit(jpeg, 500, 500);
        long used = threads.getThreadAllocatedBytes(Thread.currentThread().getId()) - before;
        assertEquals(500, read(small).getWidth());
        assertTrue(used < 4000L * 3000 * 3 / 3, "allocated " + used); // 통째로 풀면 36MB 이상
    }

    // 다 풀어야 하는 형식도 큰 그림은 건너뛰어 읽어 메모리에 상한을 둔다
    @Test
    void largeBitmapsAreNotDecodedWhole() throws IOException {
        var bmp = write(quarters(new BufferedImage(4500, 3000, BufferedImage.TYPE_BYTE_INDEXED)), "bmp", false);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        S2ImageUtil.resizeToFit(bmp, 500, 500);
        long before = threads.getThreadAllocatedBytes(Thread.currentThread().getId());
        var small = read(S2ImageUtil.resizeToFit(bmp, 500, 500));
        long used = threads.getThreadAllocatedBytes(Thread.currentThread().getId()) - before;
        assertEquals("500x333", size(small));
        assertEquals(QUARTERS[0].getRed(), red(small, 100, 100), 12);
        assertTrue(used < 4500L * 3000, "allocated " + used); // 통째로 풀면 13MB 이상
    }

    @Test
    void progressiveJpegUsesOnlyTheFinishedPicture() throws IOException {
        var source = quarters(new BufferedImage(600, 400, BufferedImage.TYPE_3BYTE_BGR));
        var plain = shrink(write(source, "jpg", false), 150, 100);
        var progressive = shrink(write(source, "jpg", true), 150, 100);
        assertNotNull(progressive);
        for (int y = 0; y < 100; y += 3) {
            for (int x = 0; x < 150; x += 3) {
                assertEquals(red(plain, x, y), red(progressive, x, y), 3);
            }
        }
    }

    @Test
    void interlacedPngAndOtherFormatsStillShrink() throws IOException {
        var source = quarters(new BufferedImage(400, 300, BufferedImage.TYPE_3BYTE_BGR));
        var interlaced = write(source, "png", true);
        assertNull(shrink(interlaced, 100, 75), "not line by line");
        for (var image : new byte[][] { interlaced, write(source, "bmp", false), write(source, "gif", false) }) {
            var result = S2ImageUtil.imageResize(new ByteArrayInputStream(image), 100, 100, true);
            assertEquals("100x75", result.getWidth() + "x" + result.getHeight());
            assertEquals(QUARTERS[0].getRed(), red(result, 20, 20), 12);
            assertEquals(QUARTERS[1].getRed(), red(result, 80, 20), 25);
        }
    }

    // 폭은 넓고 줄은 몇 개뿐인 그림은 줄 버퍼가 그림보다 커진다
    @Test
    void flatImagesAreReadWhole() throws IOException {
        var flat = write(new BufferedImage(20_000, 10, BufferedImage.TYPE_3BYTE_BGR), "png", false);
        assertNull(shrink(flat, 500, 1));
        assertEquals("500x1", size(read(S2ImageUtil.resizeToFit(flat, 500, 500))));
    }

    // 보이지 않는 픽셀에 남은 색이 가장자리에 번지지 않아야 한다
    @Test
    void hiddenColorsDoNotBleedIntoEdges() throws IOException {
        var image = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 200; y++) {
            for (int x = 0; x < 200; x++) {
                image.setRGB(x, y, x < 101 ? 0xffff0000 : 0x0000ff00);
            }
        }
        var small = shrink(write(image, "png", false), 50, 50);
        for (int x = 0; x < 50; x++) {
            var color = new Color(small.getRGB(x, 25), true);
            assertTrue(color.getAlpha() == 0 || color.getRed() == 255 && color.getGreen() == 0, x + " " + color);
        }
        assertEquals(255, small.getRGB(0, 25) >>> 24);
        assertEquals(0, small.getRGB(49, 25) >>> 24);
    }

    // 비율을 두 번 적용해 1439x960 이 됐다
    @Test
    void theLongSideFitsTheLimitExactly() throws IOException {
        var photo = write(new BufferedImage(2048, 1366, BufferedImage.TYPE_3BYTE_BGR), "jpg", false);
        assertEquals("1440x960", size(read(S2ImageUtil.resizeToFit(photo, 1440, 1440))));
        assertEquals("1440x960", size(read(S2ImageUtil.sanitizeToFit(photo, 1440, 1440))));
    }

    private static String size(BufferedImage image) {
        return image.getWidth() + "x" + image.getHeight();
    }
}
