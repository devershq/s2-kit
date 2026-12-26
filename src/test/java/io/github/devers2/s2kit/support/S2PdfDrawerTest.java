package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.zip.DeflaterOutputStream;

import javax.imageio.ImageIO;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceCMYK;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;

/**
 * Pictures that would hold the CPU or use up the memory are left out when a page is drawn, and the rest of the page is drawn.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 쪽을 그릴 때 CPU 를 붙들거나 메모리를 바닥낼 그림만 빼고 나머지는 그리는지 확인합니다.
 */
class S2PdfDrawerTest {

    /** 왼쪽 아래에는 시험할 그림, 오른쪽 위에는 빨간 사각형 */
    private static BufferedImage draw(PDDocument document, PDImageXObject picture) throws IOException {
        var page = new PDPage(new PDRectangle(100, 100));
        document.addPage(page);
        try (var content = new PDPageContentStream(document, page)) {
            content.drawImage(picture, 0, 0, 50, 50);
            content.setNonStrokingColor(Color.RED);
            content.addRect(60, 60, 30, 30);
            content.fill();
        }
        return render(document);
    }

    private static BufferedImage render(PDDocument document) throws IOException {
        var pdf = new ByteArrayOutputStream();
        document.save(pdf);
        return assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            try (var image = S2PdfUtil.pdfToImage(pdf.toByteArray(), 1, 72, "png", null)) {
                return ImageIO.read(image);
            }
        });
    }

    private static void assertLeftOut(BufferedImage page, String name) {
        assertEquals(0xFFFFFFFF, page.getRGB(25, 75), name);
        assertEquals(0xFFFF0000, page.getRGB(75, 25), name);
    }

    private static PDImageXObject picture(PDDocument document, byte[] data, COSBase filter, int width, int height, int bits, PDColorSpace colors)
            throws IOException {
        return new PDImageXObject(document, new ByteArrayInputStream(data), filter, width, height, bits, colors);
    }

    private static BufferedImage blue(int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.BLUE);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return image;
    }

    private static byte[] jpeg() throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(blue(64, 64), "jpg", out);
        return out.toByteArray();
    }

    /** 크기를 크게 속인 JPEG */
    private static byte[] hugeJpeg() throws IOException {
        var jpeg = jpeg();
        int at = 2;
        while ((jpeg[at + 1] & 0xFF) != 0xC0) {
            at += 2 + ByteBuffer.wrap(jpeg).getShort(at + 2);
        }
        ByteBuffer.wrap(jpeg).putShort(at + 5, (short) 30_000).putShort(at + 7, (short) 30_000);
        return jpeg;
    }

    private static byte[] deflate(byte[] data) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var deflater = new DeflaterOutputStream(out)) {
            deflater.write(data);
        }
        return out.toByteArray();
    }

    private static void inline(PDDocument document, String header, byte[] data) throws IOException {
        var content = new ByteArrayOutputStream();
        content.writeBytes(("q 50 0 0 50 0 0 cm BI " + header + " ID ").getBytes(StandardCharsets.ISO_8859_1));
        content.writeBytes(data);
        content.writeBytes("\nEI Q 1 0 0 rg 60 60 30 30 re f\n".getBytes(StandardCharsets.ISO_8859_1));
        var page = new PDPage(new PDRectangle(100, 100));
        page.setContents(new PDStream(document, new ByteArrayInputStream(content.toByteArray())));
        document.addPage(page);
    }

    @Test
    void ordinaryPicturesAreDrawn() throws IOException {
        var afterNewline = new byte[jpeg().length + 1];
        afterNewline[0] = '\n';
        System.arraycopy(jpeg(), 0, afterNewline, 1, jpeg().length);
        for (var data : new byte[][] { jpeg(), afterNewline }) {
            try (var document = new PDDocument()) {
                var page = draw(document, picture(document, data, COSName.DCT_DECODE, 64, 64, 8, PDDeviceRGB.INSTANCE));
                assertTrue(new Color(page.getRGB(25, 75)).getBlue() > 240 && new Color(page.getRGB(25, 75)).getRed() < 15);
            }
        }
        try (var document = new PDDocument()) {
            var masked = LosslessFactory.createFromImage(document, blue(64, 64));
            masked.getCOSObject().setItem(COSName.SMASK, LosslessFactory.createFromImage(document, new BufferedImage(8, 8, BufferedImage.TYPE_BYTE_GRAY)));
            assertEquals(0xFFFFFFFF, draw(document, masked).getRGB(25, 75), "a black soft mask hides the picture");
        }
        try (var document = new PDDocument()) {
            inline(document, "/W 64 /H 64 /BPC 8 /CS /RGB /F [/Fl /DCT]", deflate(jpeg()));
            assertTrue(new Color(render(document).getRGB(25, 75)).getBlue() > 240);
        }
    }

    @Test
    void jpegsThatHoldTheCpuAreLeftOut() throws IOException {
        var layers = S2ImageGuardTest.layered(4000, 4000, 200);
        var twice = new COSArray();
        twice.add(COSName.FLATE_DECODE);
        twice.add(COSName.DCT_DECODE);
        try (var document = new PDDocument()) {
            assertLeftOut(draw(document, picture(document, layers, COSName.DCT_DECODE, 4000, 4000, 8, PDDeviceCMYK.INSTANCE)), "CMYK");
        }
        try (var document = new PDDocument()) {
            assertLeftOut(draw(document, picture(document, deflate(layers), twice, 4000, 4000, 8, PDDeviceRGB.INSTANCE)), "Flate + DCT");
        }
        try (var document = new PDDocument()) {
            var masked = LosslessFactory.createFromImage(document, blue(64, 64));
            masked.getCOSObject().setItem(COSName.SMASK, picture(document, layers, COSName.DCT_DECODE, 4000, 4000, 8, PDDeviceGray.INSTANCE));
            assertLeftOut(draw(document, masked), "soft mask");
        }
        for (var header : new String[] { "/F /DCT", "/F [/DCT]", "/Filter /DCTDecode" }) {
            try (var document = new PDDocument()) {
                inline(document, "/W 4000 /H 4000 /BPC 8 /CS /RGB " + header, layers);
                assertLeftOut(render(document), "inline " + header);
            }
        }
        try (var document = new PDDocument()) {
            inline(document, "/W 4000 /H 4000 /BPC 8 /CS /RGB /F [/Fl /DCT]", deflate(layers));
            assertLeftOut(render(document), "inline Flate + DCT");
        }
    }

    @Test
    void picturesClaimingAHugeSizeAreLeftOut() throws IOException {
        var zeros = deflate(new byte[1000]);
        try (var document = new PDDocument()) {
            assertLeftOut(draw(document, picture(document, hugeJpeg(), COSName.DCT_DECODE, 64, 64, 8, PDDeviceRGB.INSTANCE)), "JPEG");
        }
        try (var document = new PDDocument()) {
            assertLeftOut(draw(document, picture(document, zeros, COSName.FLATE_DECODE, 20_000, 20_000, 8, PDDeviceRGB.INSTANCE)), "Flate");
        }
        try (var document = new PDDocument()) {
            assertLeftOut(draw(document, picture(document, zeros, COSName.FLATE_DECODE, 40_000, 40_000, 1, PDDeviceGray.INSTANCE)), "1 bit");
        }
        try (var document = new PDDocument()) {
            // 그림과 마스크를 큰 쪽에 맞춰 늘린다. 각각은 작아도 합치면 크다
            var wide = picture(document, zeros, COSName.FLATE_DECODE, 60_000, 1, 8, PDDeviceRGB.INSTANCE);
            wide.getCOSObject().setItem(COSName.SMASK, picture(document, zeros, COSName.FLATE_DECODE, 1, 60_000, 8, PDDeviceGray.INSTANCE));
            assertLeftOut(draw(document, wide), "mask");
        }
        try (var document = new PDDocument()) {
            inline(document, "/W 20000 /H 20000 /BPC 8 /CS /RGB /F /Fl", zeros);
            assertLeftOut(render(document), "inline");
        }
    }

    // 하나하나는 괜찮아도 수십 장이면 쪽 하나가 몇 분씩 걸린다
    @Test
    void aPageStopsAddingPicturesAtSomePoint() throws IOException {
        var budget = new S2PdfDrawer.Budget();
        for (int i = 0; i < 20; i++) {
            budget.add(S2ImageUtil.MAX_PIXELS);
        }
        assertThrows(IOException.class, () -> budget.add(1));
    }

    // PDF 에는 작다고, JPEG 에는 크다고 적은 그림. PDFBox 는 JPEG 에 적힌 크기로 메모리를 잡는다
    @Test
    void shrinkingAlsoChecksTheSizeInsideTheJpeg() throws IOException {
        try (var document = new PDDocument()) {
            var picture = picture(document, hugeJpeg(), COSName.DCT_DECODE, 2000, 2000, 8, PDDeviceCMYK.INSTANCE);
            var error = assertThrows(S2LocalizedIOException.class, () -> S2PdfImages.readShrunk(picture, 500, 500));
            assertTrue(error.getMessage().contains("30000x30000"), error.getMessage());
        }
    }
}
