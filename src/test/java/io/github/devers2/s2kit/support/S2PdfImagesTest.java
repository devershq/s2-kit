package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import java.util.zip.DeflaterOutputStream;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.color.PDCalRGB;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceCMYK;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Colors and quality of pictures put into a PDF or shrunk inside one.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * PDF 에 넣거나 PDF 안에서 줄인 그림의 색과 화질을 확인합니다.
 */
class S2PdfImagesTest {

    @TempDir
    Path dir;

    @FunctionalInterface
    private interface Picture {
        PDImageXObject in(PDDocument document) throws IOException;
    }

    /** 그림마다 A4 한 쪽을 채운 PDF */
    private Path pdf(Picture... pictures) throws IOException {
        var file = dir.resolve("source.pdf");
        try (var document = new PDDocument()) {
            for (var picture : pictures) {
                var page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    content.drawImage(picture.in(document), 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
                }
            }
            document.save(file.toFile());
        }
        return file;
    }

    /** 쪽마다 하나씩 든 그림을 {@code read} 로 읽는다 */
    private static <T> List<T> pictures(Path pdf, Reader<PDImageXObject, T> read) throws IOException {
        try (var document = Loader.loadPDF(pdf.toFile())) {
            var results = new ArrayList<T>();
            for (var page : document.getPages()) {
                var resources = page.getResources();
                results.add(read.apply((PDImageXObject) resources.getXObject(resources.getXObjectNames().iterator().next())));
            }
            return results;
        }
    }

    @FunctionalInterface
    private interface Reader<T, R> {
        R apply(T value) throws IOException;
    }

    private static byte[] write(BufferedImage image, String format) throws IOException {
        var out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, out));
        return out.toByteArray();
    }

    private static byte[] deflate(byte[] data) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var deflater = new DeflaterOutputStream(out)) {
            deflater.write(data);
        }
        return out.toByteArray();
    }

    /** 1픽셀 흑백 세로 줄무늬. 줄마다 흑백 순서를 섞어 지나치게 잘 압축되지 않게 한다 */
    private static BufferedImage stripes(int type) {
        var random = new Random(1);
        var image = new BufferedImage(1240, 1754, type);
        for (int y = 0; y < 1754; y++) {
            int first = random.nextInt(2);
            for (int x = 0; x < 1240; x++) {
                image.setRGB(x, y, (x + first) % 2 == 0 ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        return image;
    }

    // PDFBox 는 회색 그림을 밝게 바꿔 저장한다(128 → 188)
    @Test
    void grayPicturesKeepTheirBrightness() throws IOException {
        for (int bits : new int[] { 8, 16 }) {
            for (boolean alpha : new boolean[] { false, true }) {
                var model = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_GRAY), alpha, false, alpha ? 3 : 1,
                        bits == 8 ? DataBuffer.TYPE_BYTE : DataBuffer.TYPE_USHORT);
                var image = new BufferedImage(model, model.createCompatibleWritableRaster(300, 200), false, null);
                int unit = bits == 8 ? 1 : 257;
                for (int i = 0; i < 300 * 200; i++) {
                    image.getRaster().setPixel(i % 300, i / 300, new int[] { (i % 300 < 150 ? 64 : 192) * unit, 255 * unit });
                }
                var png = write(image, "png");
                for (int dpi : new int[] { 0, 10 }) { // 그대로, 줄여서
                    var target = dir.resolve("gray.pdf");
                    S2PdfUtil.renderImageToPdfFile(null, png, target, dpi);
                    var stored = pictures(target, PDImageXObject::getImage).get(0);
                    var message = bits + " bits, alpha " + alpha + ", dpi " + dpi;
                    assertEquals(dpi == 0, stored.getWidth() == 300, message);
                    assertEquals(64, stored.getRGB(stored.getWidth() / 4, 5) & 0xFF, message);
                    assertEquals(192, stored.getRGB(stored.getWidth() * 3 / 4, 5) & 0xFF, message);
                }
            }
        }
    }

    // PDFBox 는 두 색만 쓴 그림을 흑백으로 바꿔, 빨간 도장이 검게 나왔다
    @Test
    void twoColorPicturesKeepTheirColors() throws IOException {
        for (int[] colors : new int[][] { { 0xCC0000, 0xFFFFFF }, { 0x404040, 0xC0C0C0 }, { 0xFFFFFF, 0x000000 } }) {
            var palette = new IndexColorModel(1, 2, new int[] { colors[0], colors[1] }, 0, false, -1, DataBuffer.TYPE_BYTE);
            var image = new BufferedImage(200, 100, BufferedImage.TYPE_BYTE_BINARY, palette);
            for (int i = 0; i < 200 * 100; i++) {
                image.getRaster().setSample(i % 200, i / 200, 0, i % 200 / 100);
            }
            var target = dir.resolve("stamp.pdf");
            S2PdfUtil.renderImageToPdfFile(null, write(image, "png"), target, 0);
            var stored = pictures(target, PDImageXObject::getImage).get(0);
            assertEquals(colors[0], stored.getRGB(50, 50) & 0xFFFFFF);
            assertEquals(colors[1], stored.getRGB(150, 50) & 0xFFFFFF);
        }
    }

    // 픽셀을 건너뛰어 읽어, 스캔 문서를 반으로 줄이면 글자의 획과 가는 선이 빠졌다
    @Test
    void shrinkingBlendsThinLines() throws IOException {
        var color = stripes(BufferedImage.TYPE_INT_RGB);
        var gray = stripes(BufferedImage.TYPE_BYTE_GRAY);
        var fourBits = new byte[620 * 1754];
        var cmyk = new byte[1240 * 1754 * 4]; // 검정 잉크만
        for (int i = 0; i < 1240 * 1754; i++) {
            int value = gray.getRaster().getSample(i % 1240, i / 1240, 0);
            fourBits[i / 2] |= (byte) ((value & 0x0F) << (i % 2 == 0 ? 4 : 0));
            cmyk[i * 4 + 3] = (byte) (255 - value);
        }
        var black = Math.round(PDDeviceCMYK.INSTANCE.toRGB(new float[] { 0, 0, 0, 1 })[1] * 255);
        try (var document = new PDDocument()) {
            var calibrated = JPEGFactory.createFromImage(document, color, 0.95f);
            calibrated.setColorSpace(new PDCalRGB()); // 기본값은 값과 밝기가 비례해, 같은 값도 더 밝게 보인다
            var expected = new LinkedHashMap<PDImageXObject, Integer>();
            expected.put(JPEGFactory.createFromImage(document, color, 0.95f), 127);
            expected.put(JPEGFactory.createFromImage(document, gray, 0.95f), 127);
            expected.put(calibrated, 188);
            expected.put(S2PdfImages.lossless(document, color), 127);
            expected.put(S2PdfImages.lossless(document, gray), 127);
            expected.put(new PDImageXObject(document, new ByteArrayInputStream(deflate(fourBits)), COSName.FLATE_DECODE, 1240, 1754, 4,
                    PDDeviceGray.INSTANCE), 127);
            expected.put(new PDImageXObject(document, new ByteArrayInputStream(deflate(cmyk)), COSName.FLATE_DECODE, 1240, 1754, 8,
                    PDDeviceCMYK.INSTANCE), (black + 255) / 2);
            var invertedCmyk = new byte[cmyk.length];
            for (int i = 0; i < cmyk.length; i++) {
                invertedCmyk[i] = (byte) ~cmyk[i];
            }
            var inverted = new PDImageXObject(document, new ByteArrayInputStream(deflate(invertedCmyk)), COSName.FLATE_DECODE, 1240, 1754, 8,
                    PDDeviceCMYK.INSTANCE);
            var decode = new COSArray();
            decode.setFloatArray(new float[] { 1, 0, 1, 0, 1, 0, 1, 0 });
            inverted.setDecode(decode);
            expected.put(inverted, (black + 255) / 2);
            int number = 0;
            for (var entry : expected.entrySet()) {
                number++;
                for (int width : new int[] { 620, 310 }) {
                    var small = S2PdfImages.readShrunk(entry.getKey(), width, width * 1754 / 1240);
                    assertEquals(width, small.getWidth());
                    for (int x = 5; x < width - 5; x++) {
                        assertEquals(entry.getValue(), small.getRGB(x, 300) >> 8 & 0xFF, 12, "picture " + number + ", " + width + ", x=" + x);
                    }
                }
            }
        }
    }

    @Test
    void shrunkPicturesReplaceTheOriginalsAndGrayStaysGray() throws IOException {
        var color = stripes(BufferedImage.TYPE_INT_RGB);
        color.setRGB(0, 0, 0xFF0000);
        color.setRGB(1, 0, 0xFF0000);
        var gray = stripes(BufferedImage.TYPE_BYTE_GRAY);
        var source = pdf(document -> JPEGFactory.createFromImage(document, gray, 0.95f), document -> S2PdfImages.lossless(document, color),
                document -> LosslessFactory.createFromImage(document, stripes(BufferedImage.TYPE_INT_RGB))); // 회색뿐인데 RGB 로 저장된 그림
        var target = dir.resolve("small.pdf");
        assertTrue(S2PdfUtil.shrinkPdfImages(source, target, 75));
        assertEquals(List.of("620 DeviceGray", "620 DeviceRGB", "620 DeviceGray"),
                pictures(target, image -> image.getWidth() + " " + image.getColorSpace().getName()));
        assertTrue(Files.size(target) < Files.size(source));
        assertFalse(S2PdfUtil.shrinkPdfImages(target, dir.resolve("again.pdf"), 75), "nothing left to shrink");
    }

    // PDF 에서는 PDF 에 적힌 색 공간만 따른다. JPEG 안의 프로필로 한 번 더 바꾸면 색이 달라진다
    @Test
    void theColorProfileInsideAJpegIsNotApplied() throws IOException {
        var image = new BufferedImage(1240, 1754, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 1240 * 1754; i++) {
            image.setRGB(i % 1240, i / 1240, 0x4080C0);
        }
        var plain = write(image, "jpg");
        var profile = ICC_Profile.getInstance(ColorSpace.CS_LINEAR_RGB).getData();
        var jpeg = new ByteArrayOutputStream();
        int afterJfif = 4 + ((plain[4] & 0xFF) << 8 | plain[5] & 0xFF);
        jpeg.write(plain, 0, afterJfif);
        jpeg.write(new byte[] { (byte) 0xFF, (byte) 0xE2, (byte) (profile.length + 16 >> 8), (byte) (profile.length + 16) });
        jpeg.write("ICC_PROFILE\0\1\1".getBytes(StandardCharsets.ISO_8859_1));
        jpeg.write(profile);
        jpeg.write(plain, afterJfif, plain.length - afterJfif);
        var source = pdf(document -> new PDImageXObject(document, new ByteArrayInputStream(jpeg.toByteArray()), COSName.DCT_DECODE, 1240, 1754, 8,
                PDDeviceRGB.INSTANCE));
        var target = dir.resolve("small.pdf");
        assertTrue(S2PdfUtil.shrinkPdfImages(source, target, 75));
        int stored = pictures(target, PDImageXObject::getImage).get(0).getRGB(300, 400);
        assertEquals(0x40, stored >> 16 & 0xFF, 3);
        assertEquals(0x80, stored >> 8 & 0xFF, 3);
        assertEquals(0xC0, stored & 0xFF, 3);
    }

    @Test
    void damagedPicturesAreLeftAsTheyAre() throws IOException {
        var samples = new byte[1240 * 1754 * 3];
        new Random(2).nextBytes(samples);
        var jpeg = write(stripes(BufferedImage.TYPE_INT_RGB), "jpg");
        var source = pdf(
                document -> new PDImageXObject(document, new ByteArrayInputStream(deflate(Arrays.copyOf(samples, samples.length / 2))),
                        COSName.FLATE_DECODE, 1240, 1754, 8, PDDeviceRGB.INSTANCE), // 중간에 끊긴 그림
                document -> new PDImageXObject(document, new ByteArrayInputStream(jpeg), COSName.DCT_DECODE, 1240, 1600, 8,
                        PDDeviceRGB.INSTANCE)); // PDF 에 적힌 크기와 다른 JPEG
        var target = dir.resolve("small.pdf");
        assertFalse(S2PdfUtil.shrinkPdfImages(source, target, 75));
        assertTrue(Files.notExists(target));
    }
}
