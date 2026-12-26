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
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;

import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.color.PDIndexed;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import io.github.devers2.s2kit.S2KitMessages;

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
    private static final List<String> UNTIL_JPEG = List.of(COSName.DCT_DECODE.getName(), COSName.DCT_DECODE_ABBREVIATION.getName());
    /** 다 줄이기 전에 먼저 줄여 볼 곳의 수 */
    private static final int SAMPLES = 8;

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
     * <p>
     * 줄여도 저장 크기가 작아지지 않을 그림은 되도록 미리 알아내 줄이지 않는다. JPEG 은 머리글만 보고, 글자·표처럼 아주 잘 압축된 무손실 그림은
     * 몇 군데만 줄여 보고 안다. 어림이므로 놓칠 수 있어, 부르는 쪽도 저장한 크기를 견줘야 한다.
     *
     * @param image  PDF 안의 그림
     * @param width  목표 너비 (원본 이하)
     * @param height 목표 높이 (원본 이하)
     * @return 줄인 그림. 줄여도 작아지지 않을 것이면 {@code null}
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
        var jpeg = readJpeg(image);
        if (image.getBitsPerComponent() == 8 && (bands == 1 || bands == 3 || bands == 4) && sourceWidth <= MAX_WIDTH
                && S2ImageShrinker.isSuitable(sourceWidth, sourceHeight)
                && (inverted || Arrays.equals(decode, normal))) {
            if (jpeg != null && bands != 4 && !(colors instanceof PDIndexed)) {
                if (S2ImageUtil.isCompactJpeg(jpeg, (double) sourceWidth / width)) {
                    return null;
                }
                var shrunk = readShrunkJpeg(image, jpeg, width, height);
                if (shrunk != null) {
                    return convertColors(shrunk, colors, inverted);
                }
            }
            if (jpeg == null || detailed) { // JPEG 은 여기서 PDFBox 가 통째로 푼다
                return readShrunkLines(image, width, height, inverted);
            }
        }
        // 드문 형식(8비트가 아닌 그림, 큰 CMYK JPEG 등)은 PDFBox 로 푼다. 메모리를 너무 많이 쓸 때만 건너뛰어 읽는다
        int step = 1;
        while ((long) (sourceWidth / step) * (sourceHeight / step) > S2ImageUtil.MAX_DETAIL_PIXELS
                && Math.min(sourceWidth / width, sourceHeight / height) >= step * 2) {
            step *= 2;
        }
        requireSize(sourceWidth / step, sourceHeight / step, bands + 4);
        return S2ImageUtil.scaleToFit(image.getImage(null, step), width, height);
    }

    /** JPEG 으로 넣은 그림이면 그 파일 내용. 색이나 크기에 따라 PDFBox 가 바로 풀기도 하므로 {@link #checkJpeg}를 먼저 거친다 */
    static byte[] readJpeg(PDImageXObject image) throws IOException {
        if (jpegFilter(image.getStream().getFilters()) < 0) {
            return null;
        }
        try (var input = image.createInputStream(UNTIL_JPEG)) {
            return checkJpeg(input.readAllBytes());
        }
    }

    /**
     * JPEG 필터의 위치. 없으면 -1. PDFBox 는 되풀이된 필터를 하나로 줄이기도 하므로, 여기서 본 것과 다른 내용이 풀리지 않게 특이한 순서는 받지
     * 않는다.
     */
    static int jpegFilter(List<COSName> filters) throws IOException {
        for (int i = 0; i < filters.size(); i++) {
            if (UNTIL_JPEG.contains(filters.get(i).getName())) {
                if (i != filters.size() - 1 || filters.stream().distinct().count() != filters.size()) {
                    throw new IOException("Unusual filters for a JPEG: " + filters);
                }
                return i;
            }
        }
        return -1;
    }

    /** 풀어도 되는 JPEG 인지 확인한다. PDFBox 는 PDF 가 아니라 JPEG 에 적힌 크기로 메모리를 잡는다 */
    static byte[] checkJpeg(byte[] data) throws IOException {
        // PDFBox 도 앞에 붙은 줄바꿈 하나는 건너뛴다
        var jpeg = data.length > 0 && data[0] == '\n' ? Arrays.copyOfRange(data, 1, data.length) : data;
        S2PdfEngine.withImageReader(jpeg, reader -> {
            requireSize(reader.getWidth(0), reader.getHeight(0), 8);
            return null;
        });
        return jpeg;
    }

    /** 풀 때 드는 메모리가 {@link S2ImageGuard#MAX_BYTES}를 넘으면 거절한다 */
    static void requireSize(long width, long height, int pixelBytes) throws IOException {
        if (width * height > S2ImageGuard.MAX_BYTES / pixelBytes) {
            throw new S2LocalizedIOException("Image resolution is too large: " + width + "x" + height + " (" + pixelBytes + " bytes per pixel)",
                    S2KitMessages.key("s2kit.image.tooLarge"));
        }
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

    private static BufferedImage readShrunkJpeg(PDImageXObject image, byte[] jpeg, int width, int height) throws IOException {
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
        S2ImageUtil.eachJpegSegment(jpeg, (marker, start, end) -> {
            if (marker == 0xE2) {
                jpeg[start] = 0; // "ICC_PROFILE" 의 첫 글자
            }
        });
    }

    private static BufferedImage readShrunkLines(PDImageXObject image, int width, int height, boolean inverted) throws IOException {
        int sourceWidth = image.getWidth();
        int sourceHeight = image.getHeight();
        // 줄인 그림의 픽셀당 6비트도 안 될 만큼 잘 압축된 그림만 커질 수 있다(재 본 것은 4.3비트까지였다). 스캔·사진은 늘 작아진다
        if (image.getStream().getFilters().equals(List.of(COSName.FLATE_DECODE))
                && image.getCOSObject().getLength() * 8L < 6L * width * height && height >= SAMPLES * 16
                && sourceWidth >= 64 && (long) sourceWidth * sourceHeight <= S2ImageUtil.MAX_PIXELS) {
            var source = Unpacked.of(image.getCOSObject(), sourceWidth * image.getColorSpace().getNumberOfComponents(), sourceHeight);
            return growsWhenShrunk(image, source, width, height, inverted) ? null
                    : shrinkLines(image, source.from(0), sourceHeight, width, height, inverted);
        }
        try (var input = image.createInputStream()) {
            return shrinkLines(image, line -> fill(line, input), sourceHeight, width, height, inverted);
        }
    }

    /**
     * 고르게 뽑은 몇 군데(합쳐서 전체의 1/10)만 줄여 저장해 보고, 원본의 같은 곳보다 커지는지 본다. 글자처럼 경계가 또렷한 그림은 줄이면 경계마다
     * 중간색이 생겨, 픽셀이 줄어도 저장 크기는 커지기 쉽다.
     */
    private static boolean growsWhenShrunk(PDImageXObject image, Unpacked source, int width, int height, boolean inverted) throws IOException {
        int sourceHeight = image.getHeight();
        int rows = Math.max(8, height / (SAMPLES * 10));
        int lines = Math.max(1, (int) Math.round((double) rows * sourceHeight / height));
        var samples = new S2ImageShrinker.Lines[SAMPLES];
        long before = 0;
        for (int i = 0; i < SAMPLES; i++) {
            // 같은 간격으로 뽑으면 줄 간격이 일정한 표에서 글자 줄만, 또는 빈 줄만 걸릴 수 있어 조금씩 어긋나게 한다
            var room = (double) sourceHeight / SAMPLES - lines;
            int start = (int) (i * (double) sourceHeight / SAMPLES + i * 0.618 % 1 * room);
            samples[i] = source.from(start);
            before += source.packedBytes(start, start + lines);
        }
        var next = new int[1];
        var small = shrinkLines(image, line -> samples[next[0]++ / lines].next(line), SAMPLES * lines, width, SAMPLES * rows, inverted);
        try (var scratch = new PDDocument()) {
            // 조각은 전체보다 덜 압축돼 조금 크게 나온다. 그만큼 여유를 둔다
            return lossless(scratch, small).getCOSObject().getLength() > before * 1.15;
        }
    }

    /** {@code lineCount} 줄을 받아 줄이고 RGB 나 회색으로 바꾼다 */
    private static BufferedImage shrinkLines(PDImageXObject image, S2ImageShrinker.Lines lines, int lineCount, int width, int height,
            boolean inverted) throws IOException {
        int sourceWidth = image.getWidth();
        var colors = image.getColorSpace();
        if (!(colors instanceof PDIndexed)) {
            return convertColors(S2ImageShrinker.shrinkSamples(lines, colors.getNumberOfComponents(), sourceWidth, lineCount, width, height),
                    colors, inverted);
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
            lines.next(numbers);
            for (int x = 0; x < sourceWidth; x++) {
                System.arraycopy(palette[numbers[x] & 0xFF], 0, samples, x * 3, 3);
            }
        }, 3, sourceWidth, lineCount, width, height);
    }

    /** Flate 압축을 푼 그림. 줄마다 압축된 데이터를 어디까지 읽었는지 적어 두어, 원본의 어느 부분이 몇 바이트인지 알 수 있다 */
    private static final class Unpacked extends OutputStream {

        private final int lineLength;
        private final byte[][] lines;
        /** ends[y] = y 줄을 다 풀었을 때까지 읽은 압축된 바이트 수 */
        private final long[] ends;
        private long read;
        private int line;
        private int filled;

        private Unpacked(int lineLength, int lineCount) {
            this.lineLength = lineLength;
            lines = new byte[lineCount][];
            ends = new long[lineCount];
        }

        static Unpacked of(COSStream stream, int lineLength, int lineCount) throws IOException {
            var result = new Unpacked(lineLength, lineCount);
            try (var packed = result.counting(stream.createRawInputStream())) {
                FilterFactory.INSTANCE.getFilter(COSName.FLATE_DECODE).decode(packed, result, stream, 0);
            }
            if (result.line < lineCount) {
                throw endsEarly();
            }
            return result;
        }

        /** 읽은 바이트 수를 {@code read} 에 센다 */
        private InputStream counting(InputStream packed) {
            return new FilterInputStream(packed) {
                @Override
                public int read() throws IOException {
                    int value = super.read();
                    read += value < 0 ? 0 : 1;
                    return value;
                }

                @Override
                public int read(byte[] bytes, int offset, int length) throws IOException {
                    int count = super.read(bytes, offset, Math.min(length, 512)); // 조금씩 읽어야 줄마다 센 값이 정확하다
                    read += Math.max(0, count);
                    return count;
                }
            };
        }

        @Override
        public void write(int value) {
            write(new byte[] { (byte) value }, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) {
            int from = offset;
            while (from < offset + length && line < lines.length) {
                if (filled == 0) {
                    lines[line] = new byte[lineLength];
                }
                int count = Math.min(offset + length - from, lineLength - filled);
                System.arraycopy(bytes, from, lines[line], filled, count);
                from += count;
                filled += count;
                if (filled == lineLength) {
                    ends[line++] = read;
                    filled = 0;
                }
            }
        }

        /** {@code start} 줄부터 차례로 */
        S2ImageShrinker.Lines from(int start) {
            var next = new int[] { start };
            return samples -> System.arraycopy(lines[next[0]++], 0, samples, 0, lineLength);
        }

        /** {@code start} 줄부터 {@code end} 줄 앞까지가 압축된 데이터에서 차지하는 바이트 수 */
        long packedBytes(int start, int end) {
            return ends[end - 1] - (start == 0 ? 0 : ends[start - 1]);
        }
    }

    private static void fill(byte[] line, InputStream input) throws IOException {
        if (input.readNBytes(line, 0, line.length) < line.length) {
            throw endsEarly();
        }
    }

    private static EOFException endsEarly() {
        return new EOFException("The image data ends early");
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
