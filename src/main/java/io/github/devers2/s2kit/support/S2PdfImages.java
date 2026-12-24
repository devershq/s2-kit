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
package io.github.devers2.s2kit.support;

import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferInt;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.color.PDIndexed;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * Pictures going into and coming out of a PDF, where PDFBox alone would change the colors or use much memory
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * PDF 에 넣거나 PDF 에서 꺼내는 그림. PDFBox 만 쓰면 색이 바뀌거나 메모리를 많이 쓰는 부분을 대신 처리한다.
 */
final class S2PdfImages {

    /** 이보다 넓다고 적힌 그림은 정상이 아니다(한 줄을 담는 버퍼가 너무 커지지 않게) */
    private static final int MAX_WIDTH = 100_000;
    private static final List<String> UNTIL_JPEG = List.of(COSName.DCT_DECODE.getName());

    private S2PdfImages() {
    }

    /**
     * 그림을 손실 없이 넣는다. PDFBox 에 그대로 맡기면 회색은 밝아지고(128 → 188), 두 색만 쓴 그림(빨간 도장 등)은 흑백이 된다.
     */
    static PDImageXObject lossless(PDDocument document, BufferedImage image) throws IOException {
        var colors = image.getColorModel();
        var grayAsIs = image.getType() == BufferedImage.TYPE_BYTE_GRAY;
        var misread = colors.getColorSpace().getType() == ColorSpace.TYPE_GRAY && !grayAsIs
                || colors instanceof IndexColorModel palette && palette.getPixelSize() == 1
                        && !(isBlackOrWhite(palette.getRGB(0)) && isBlackOrWhite(palette.getRGB(1)));
        var picture = grayIfPossible(misread && S2ImageShrinker.isSuitable(image.getWidth(), image.getHeight())
                ? S2ImageShrinker.toRgb(image)
                : image);
        if (picture.getType() != BufferedImage.TYPE_BYTE_GRAY) {
            return LosslessFactory.createFromImage(document, picture);
        }
        int width = picture.getWidth();
        int height = picture.getHeight();
        var samples = (byte[]) picture.getRaster().getDataElements(0, 0, width, height, null);
        var encoded = new ByteArrayOutputStream();
        FilterFactory.INSTANCE.getFilter(COSName.FLATE_DECODE).encode(new ByteArrayInputStream(samples), encoded, new COSDictionary(), 0);
        return new PDImageXObject(document, new ByteArrayInputStream(encoded.toByteArray()), COSName.FLATE_DECODE, width, height, 8,
                PDDeviceGray.INSTANCE);
    }

    private static boolean isBlackOrWhite(int argb) {
        return argb == 0xFF000000 || argb == 0xFFFFFFFF;
    }

    /** 회색뿐인 RGB 그림은 회색으로 바꾼다. RGB 로 넣으면 무손실 크기가 더 커진다(스캔 문서는 두 배쯤) */
    static BufferedImage grayIfPossible(BufferedImage image) {
        if (image.getType() != BufferedImage.TYPE_INT_RGB || !isGray(image)) {
            return image;
        }
        int width = image.getWidth();
        var gray = new BufferedImage(width, image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        int[] line = null;
        for (int y = 0; y < image.getHeight(); y++) {
            line = image.getRaster().getSamples(0, y, width, 1, 0, line);
            gray.getRaster().setSamples(0, y, width, 1, 0, line);
        }
        return gray;
    }

    private static boolean isGray(BufferedImage image) {
        int[] line = null;
        for (int y = 0; y < image.getHeight(); y++) {
            line = (int[]) image.getRaster().getDataElements(0, y, image.getWidth(), 1, line);
            for (int color : line) {
                if ((color >> 16 & 0xFF) != (color & 0xFF) || (color >> 8 & 0xFF) != (color & 0xFF)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * PDF 안의 그림을 목표 크기로 줄여 읽는다. 픽셀을 건너뛰면 스캔한 글자의 획이 빠지고, 다 풀어 놓으면 메모리를 많이 쓰므로 한 줄씩
     * 줄인다. 색은 줄인 뒤에 바꾼다(CMYK 등은 색을 바꾸는 데 시간이 많이 걸림).
     *
     * @param image  PDF 안의 그림
     * @param width  목표 너비 (원본 이하)
     * @param height 목표 높이 (원본 이하)
     * @return 줄인 그림
     * @throws IOException 그림이 깨졌거나 PDF 에 적힌 크기와 다를 때
     */
    static BufferedImage readShrunk(PDImageXObject image, int width, int height) throws IOException {
        int sourceWidth = image.getWidth();
        int sourceHeight = image.getHeight();
        var detailed = (long) sourceWidth * sourceHeight <= S2ImageUtil.MAX_DETAIL_PIXELS;
        var colors = image.getColorSpace();
        int bands = colors.getNumberOfComponents();
        var normal = colors.getDefaultDecode(8);
        var decode = image.getDecode() == null ? normal : image.getDecode().toFloatArray();
        var inverted = isInverted(decode, normal) && !(colors instanceof PDIndexed);
        if (image.getBitsPerComponent() == 8 && (bands == 1 || bands == 3 || bands == 4) && sourceWidth <= MAX_WIDTH
                && S2ImageShrinker.isSuitable(sourceWidth, sourceHeight)
                && (inverted || Arrays.equals(decode, normal))) {
            var jpeg = image.getStream().getFilters().contains(COSName.DCT_DECODE);
            if (jpeg && bands != 4 && !(colors instanceof PDIndexed)) {
                var shrunk = readShrunkJpeg(image, width, height);
                if (shrunk != null) {
                    return convertColors(shrunk, colors, inverted);
                }
            }
            if (!jpeg || detailed) { // JPEG 은 여기서 PDFBox 가 통째로 푼다
                return readShrunkLines(image, width, height, inverted);
            }
        }
        // 드문 형식(8비트가 아닌 그림, 큰 CMYK JPEG 등)은 PDFBox 로 푼다. 메모리를 너무 많이 쓸 때만 건너뛰어 읽는다
        int step = 1;
        while ((long) (sourceWidth / step) * (sourceHeight / step) > S2ImageUtil.MAX_DETAIL_PIXELS
                && Math.min(sourceWidth / width, sourceHeight / height) >= step * 2) {
            step *= 2;
        }
        return S2ImageUtil.scaleToFit(image.getImage(null, step), width, height);
    }

    /** 값을 뒤집어 저장한 그림인지 (포토샵에서 만든 CMYK JPEG 등). 이때는 샘플마다 가장 작은 값과 큰 값이 서로 바뀌어 적혀 있다 */
    private static boolean isInverted(float[] decode, float[] normal) {
        for (int i = 0; i < normal.length; i++) {
            if (decode.length != normal.length || decode[i] != normal[i ^ 1]) {
                return false;
            }
        }
        return true;
    }

    private static BufferedImage readShrunkJpeg(PDImageXObject image, int width, int height) throws IOException {
        byte[] jpeg;
        try (var input = image.createInputStream(UNTIL_JPEG)) {
            jpeg = input.readAllBytes();
        }
        dropColorProfile(jpeg);
        return S2PdfEngine.withImageReader(jpeg, reader -> {
            if (reader.getWidth(0) != image.getWidth() || reader.getHeight(0) != image.getHeight()) {
                throw new IOException("The JPEG is " + reader.getWidth(0) + "x" + reader.getHeight(0) + " but the PDF says " + image.getWidth()
                        + "x" + image.getHeight());
            }
            return S2ImageShrinker.read(reader, jpeg, width, height);
        });
    }

    /** JPEG 안의 색 프로필을 못 알아보게 한다. PDF 에서는 PDF 에 적힌 색 공간만 따르므로, 두면 색을 한 번 더 바꾼다 */
    private static void dropColorProfile(byte[] jpeg) {
        int at = 2;
        while (at + 4 < jpeg.length && (jpeg[at] & 0xFF) == 0xFF && (jpeg[at + 1] & 0xFF) != 0xDA) {
            int marker = jpeg[at + 1] & 0xFF;
            if (marker == 0xFF) {
                at++; // 채움 바이트
                continue;
            }
            if (marker == 0xE2) {
                jpeg[at + 4] = 0; // "ICC_PROFILE" 의 첫 글자
            }
            at += 2 + ((jpeg[at + 2] & 0xFF) << 8 | jpeg[at + 3] & 0xFF);
        }
    }

    private static BufferedImage readShrunkLines(PDImageXObject image, int width, int height, boolean inverted) throws IOException {
        int sourceWidth = image.getWidth();
        int sourceHeight = image.getHeight();
        var colors = image.getColorSpace();
        try (var input = image.createInputStream()) {
            if (!(colors instanceof PDIndexed)) {
                return convertColors(S2ImageShrinker.shrinkSamples(samples -> fill(samples, input), colors.getNumberOfComponents(), sourceWidth,
                        sourceHeight, width, height), colors, inverted);
            }
            // 색 번호는 섞을 수 없으므로 색으로 바꿔 줄인다
            var palette = new byte[256][3];
            for (int i = 0; i < 256; i++) {
                var color = colors.toRGB(new float[] { i });
                for (int band = 0; band < 3; band++) {
                    palette[i][band] = (byte) Math.round(color[band] * 255);
                }
            }
            var numbers = new byte[sourceWidth];
            return S2ImageShrinker.shrinkSamples(samples -> {
                fill(numbers, input);
                for (int x = 0; x < sourceWidth; x++) {
                    System.arraycopy(palette[numbers[x] & 0xFF], 0, samples, x * 3, 3);
                }
            }, 3, sourceWidth, sourceHeight, width, height);
        }
    }

    private static void fill(byte[] line, InputStream input) throws IOException {
        if (input.readNBytes(line, 0, line.length) < line.length) {
            throw new EOFException("The image data ends early");
        }
    }

    /** 샘플 값을 PDF 에 적힌 색 공간(ICC·CMYK 등)으로 해석해 RGB 로 바꾼다 */
    private static BufferedImage convertColors(BufferedImage samples, PDColorSpace colors, boolean inverted) throws IOException {
        if (inverted) {
            int[] pixels = ((DataBufferInt) samples.getRaster().getDataBuffer()).getData();
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] ^= samples.getRaster().getNumBands() == 4 ? 0xFFFFFFFF : 0xFFFFFF;
            }
        }
        if (colors instanceof PDDeviceRGB || colors instanceof PDDeviceGray) {
            return samples;
        }
        int width = samples.getWidth();
        int height = samples.getHeight();
        var raster = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, width, height, colors.getNumberOfComponents(), null);
        for (int band = 0; band < raster.getNumBands(); band++) {
            raster.setSamples(0, 0, width, height, band, samples.getRaster().getSamples(0, 0, width, height, band, (int[]) null));
        }
        return colors.toRGBImage(raster);
    }
}
