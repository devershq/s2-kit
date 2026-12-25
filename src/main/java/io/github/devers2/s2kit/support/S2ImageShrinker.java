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

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferInt;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;

import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;

/**
 * Shrinks an image while it is being read, one line at a time, so the full-size picture is never held in memory
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 이미지를 읽으면서 한 줄씩 바로 줄인다. 원본 크기의 그림을 메모리에 두지 않는다.
 * <p>
 * 읽는 쪽(ImageIO)에는 원본 크기의 그림판처럼 보이지만 픽셀을 저장하지 않고, 받은 줄에 가중치를 곱해 목표 줄 몇 개에 더한다.
 * 목표 픽셀 하나가 원본의 해당 범위를 모두 반영하므로(3차 보간을 축소 비율만큼 넓힘) 가는 선이 빠지지 않는다.
 * </p>
 */
final class S2ImageShrinker extends WritableRaster {

    /** 원본이 이보다 넓은데 {@link #MIN_HEIGHT}보다 낮으면 그림보다 줄 버퍼가 더 커진다 */
    private static final int WIDE = 16_384;
    private static final int MIN_HEIGHT = 64;
    /** 원본 한 줄이 영향을 주는 목표 줄은 많아야 5개 */
    private static final int OPEN_ROWS = 6;

    private final int sourceWidth;
    private final int sourceHeight;
    private final int channels;
    /** 투명도가 있음 */
    private boolean alpha;
    /** 샘플을 그대로 쓸 수 있는 형식(8·16비트 sRGB·회색). 그 밖에는 한 줄씩 그려 sRGB 로 바꾼다 */
    private final boolean direct;
    private final boolean wide;
    private final byte[] samples;
    /** 색을 바꾸기 전의 원본 한 줄 */
    private final BufferedImage rawLine;
    /** 줄마다 다시 쓰는 버퍼 */
    private Object rawPixels;
    private final Graphics2D converter;
    private final int[] colors;

    private final Weights across;
    private final Weights down;
    /** 색을 바꾼 원본 한 줄 (투명도가 있으면 색에 곱해 둠) */
    private final float[] line;
    /** 더하는 중인 목표 줄 (너비는 아직 원본) */
    private final float[][] rows = new float[OPEN_ROWS][];
    private final BufferedImage result;
    private final int[] resultPixels;

    /** 앞으로 버릴 흐린 그림 수 (프로그레시브 JPEG) */
    private int draftsLeft;
    private int nextX;
    private int nextLine;
    private int nextRow;

    private S2ImageShrinker(ImageTypeSpecifier type, int sourceWidth, int sourceHeight, int width, int height) {
        super(type.getSampleModel(sourceWidth, sourceHeight), type.getSampleModel(1, 1).createDataBuffer(), new Point());
        this.sourceWidth = sourceWidth;
        this.sourceHeight = sourceHeight;
        var colorModel = type.getColorModel();
        alpha = colorModel.hasAlpha();
        channels = alpha ? 4 : 3;
        direct = isDirect(colorModel);
        wide = colorModel.getTransferType() == DataBuffer.TYPE_USHORT;
        if (direct) {
            samples = new byte[sourceWidth * getNumBands()];
            rawLine = null;
            converter = null;
            colors = null;
        } else {
            samples = null;
            rawLine = type.createBufferedImage(sourceWidth, 1);
            var converted = new BufferedImage(sourceWidth, 1, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            converter = converted.createGraphics();
            converter.setComposite(AlphaComposite.Src);
            colors = ((DataBufferInt) converted.getRaster().getDataBuffer()).getData();
        }
        across = new Weights(sourceWidth, width);
        down = new Weights(sourceHeight, height);
        line = new float[sourceWidth * channels];
        result = new BufferedImage(width, height, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        resultPixels = ((DataBufferInt) result.getRaster().getDataBuffer()).getData();
    }

    /**
     * 첫 그림을 목표 크기로 줄여 읽는다. 크기를 키우는 데는 쓰지 않는다.
     *
     * @param reader 입력을 연결한 읽기 객체 (이 메서드가 입력을 소비함)
     * @param image  {@code reader} 가 읽는 파일 내용
     * @param width  목표 너비 (원본 이하)
     * @param height 목표 높이 (원본 이하)
     * @return 줄인 그림. 위에서부터 한 줄씩 받을 수 없는 그림이면 {@code null} — 입력을 다시 열어 다른 방법으로 읽어야 한다
     * @throws IOException 그림이 깨졌을 때
     */
    static BufferedImage read(ImageReader reader, byte[] image, int width, int height) throws IOException {
        // 이 두 형식만 대상 그림에 위에서부터 차례로 써 넣는다
        var format = reader.getFormatName().toLowerCase(Locale.ROOT);
        var sourceHeight = reader.getHeight(0);
        if (!(format.equals("jpeg") || format.equals("png")) || !isSuitable(reader.getWidth(0), sourceHeight)) {
            return null;
        }
        S2ImageShrinker shrinker = null;
        try {
            var types = reader.getImageTypes(0);
            if (!types.hasNext()) {
                return null;
            }
            var type = types.next();
            shrinker = new S2ImageShrinker(type, reader.getWidth(0), sourceHeight, width, height);
            shrinker.draftsLeft = format.equals("jpeg") ? Math.max(0, countScans(image, 0, image.length) - 1) : 0;
            var param = reader.getDefaultReadParam();
            param.setDestination(new BufferedImage(type.getColorModel(), shrinker, type.getColorModel().isAlphaPremultiplied(), null));
            reader.read(0, param);
            return shrinker.nextLine == sourceHeight ? shrinker.result : null;
        } catch (RuntimeException e) {
            // 줄 순서가 뒤섞인 그림(인터레이스 PNG)이거나 JDK 가 다른 방법으로 써 넣음
            return null;
        } finally {
            if (shrinker != null) {
                shrinker.dispose();
            }
        }
    }

    /** 원본이 이 크기일 때 줄 버퍼가 그림보다 작은지 */
    static boolean isSuitable(int width, int height) {
        return width <= WIDE || height >= MIN_HEIGHT;
    }

    /**
     * 이미 푼 그림을 같은 방법으로 줄인다. 크기를 키우는 데는 쓰지 않는다.
     *
     * @param image  원본 ({@link #isSuitable}인 크기)
     * @param width  목표 너비 (원본 이하)
     * @param height 목표 높이 (원본 이하)
     * @return 줄인 그림
     */
    static BufferedImage shrink(BufferedImage image, int width, int height) {
        var shrinker = new S2ImageShrinker(new ImageTypeSpecifier(image), image.getWidth(), image.getHeight(), width, height);
        try {
            shrinker.setRect(0, 0, image.getRaster());
            return shrinker.result;
        } finally {
            shrinker.dispose();
        }
    }

    /** 위에서부터 한 줄씩 채워 준다 */
    @FunctionalInterface
    interface Lines {
        /** 다음 줄의 8비트 샘플을 픽셀 순서대로 채운다 */
        void next(byte[] samples) throws IOException;
    }

    /**
     * 색으로 해석하지 않고 저장된 샘플 값 그대로 줄인다. 크기를 키우는 데는 쓰지 않는다.
     *
     * @param lines        원본 ({@link #isSuitable}인 크기)
     * @param bands        픽셀 하나의 샘플 수 (1·3·4)
     * @param sourceWidth  원본 너비
     * @param sourceHeight 원본 높이
     * @param width        목표 너비 (원본 이하)
     * @param height       목표 높이 (원본 이하)
     * @return 샘플을 빨강·초록·파랑·투명도 자리에 차례로 담은 그림 (하나뿐이면 세 자리에 같은 값)
     * @throws IOException 원본을 읽지 못했을 때
     */
    static BufferedImage shrinkSamples(Lines lines, int bands, int sourceWidth, int sourceHeight, int width, int height) throws IOException {
        var model = new ComponentColorModel(ColorSpace.getInstance(bands == 1 ? ColorSpace.CS_GRAY : ColorSpace.CS_sRGB), bands == 4, false,
                bands == 4 ? Transparency.TRANSLUCENT : Transparency.OPAQUE, DataBuffer.TYPE_BYTE);
        var shrinker = new S2ImageShrinker(new ImageTypeSpecifier(model, model.createCompatibleSampleModel(1, 1)), sourceWidth, sourceHeight,
                width, height);
        shrinker.alpha = false; // 네 번째 샘플도 투명도가 아니라 값(검정 잉크 등)이다
        while (shrinker.nextLine < sourceHeight) {
            lines.next(shrinker.samples);
            shrinker.addLine();
        }
        return shrinker.result;
    }

    /**
     * 밝기를 바꾸지 않고 8비트 sRGB 로 바꾼다. 회색 그림을 {@code getRGB} 로 읽거나 투명도가 있는 회색 그림을 {@code drawImage} 로 그리면
     * Java 가 밝게 바꾼다(128 → 188).
     */
    static BufferedImage toRgb(BufferedImage image) {
        return shrink(image, image.getWidth(), image.getHeight());
    }

    private void dispose() {
        if (converter != null) {
            converter.dispose();
        }
    }

    /**
     * JPEG 에 그림이 몇 번 나뉘어 들어 있는지. 프로그레시브 JPEG 는 흐린 그림부터 이 횟수만큼 보내고 마지막 것이 완성본이다.
     * 잘못 세면 줄 수가 맞지 않아 {@link #read}가 {@code null} 을 돌려줄 뿐 틀린 그림이 나오지는 않는다. {@link S2ImageGuard}는 이 수로 거절하므로,
     * JDK 가 쓰는 libjpeg 과 같은 규칙으로 따라간다.
     */
    static int countScans(byte[] jpeg, int from, int to) {
        int scans = 0;
        int at = from;
        while (at + 3 < to) {
            int marker = (jpeg[at] & 0xFF) == 0xFF ? jpeg[at + 1] & 0xFF : 0;
            if (marker == 0xD9) {
                break;
            } else if (hasLength(marker)) {
                scans += marker == 0xDA ? 1 : 0;
                at += 2 + ((jpeg[at + 2] & 0xFF) << 8 | jpeg[at + 3] & 0xFF);
            } else {
                at++; // 압축된 그림 데이터이거나 길이가 없는 표시
            }
        }
        return scans;
    }

    /** JPEG 표시 뒤에 길이가 적혀 있는지. libjpeg 은 모르는 표시(FF02, FFF0 등)를 만나면 길이를 읽지 않고 바로 뒤부터 이어 읽는다 */
    static boolean hasLength(int marker) {
        return marker >= 0xC0 && marker <= 0xCF || marker >= 0xDA && marker <= 0xDD || marker >= 0xE0 && marker <= 0xEF || marker == 0xFE;
    }

    private static boolean isDirect(ColorModel colorModel) {
        var colors = colorModel.getColorSpace();
        int type = colorModel.getTransferType();
        return colorModel instanceof ComponentColorModel && (colors.isCS_sRGB() || colors.getType() == ColorSpace.TYPE_GRAY)
                && (type == DataBuffer.TYPE_BYTE || type == DataBuffer.TYPE_USHORT) && !colorModel.isAlphaPremultiplied()
                && Arrays.stream(colorModel.getComponentSize()).allMatch(bits -> bits == (type == DataBuffer.TYPE_BYTE ? 8 : 16));
    }

    private static byte narrow(int sample) {
        return (byte) (sample * 255 + 32_895 >> 16);
    }

    /** JPEG: 한 줄씩 받음, 이미 푼 그림: 모든 줄을 한 번에 받음 */
    @Override
    public void setRect(int dx, int dy, Raster source) {
        for (int i = 0; i < source.getHeight(); i++) {
            requireNext(dx + source.getMinX(), dy + source.getMinY() + i);
            if (source.getWidth() != sourceWidth) {
                throw new IllegalStateException("Not a whole line");
            }
            if (draftsLeft > 0) {
                if (++nextLine == sourceHeight) {
                    nextLine = 0;
                    draftsLeft--;
                }
                continue;
            }
            var y = source.getMinY() + i;
            if (direct && wide) {
                var line16 = source.getPixels(source.getMinX(), y, sourceWidth, 1, (int[]) rawPixels);
                for (int at = 0; at < samples.length; at++) {
                    samples[at] = narrow(line16[at]);
                }
                rawPixels = line16;
            } else if (direct) {
                source.getDataElements(source.getMinX(), y, sourceWidth, 1, samples);
            } else {
                rawPixels = source.getDataElements(source.getMinX(), y, sourceWidth, 1, rawPixels);
                rawLine.getRaster().setDataElements(0, 0, sourceWidth, 1, rawPixels);
            }
            addLine();
        }
    }

    /** PNG: 픽셀 하나씩 받음 */
    @Override
    public void setPixel(int x, int y, int[] pixel) {
        requireNext(x, y);
        if (direct) {
            int bands = getNumBands();
            for (int band = 0, at = x * bands; band < bands; band++) {
                samples[at + band] = wide ? narrow(pixel[band]) : (byte) pixel[band];
            }
        } else {
            rawLine.getRaster().setPixel(x, 0, pixel);
        }
        if (++nextX == sourceWidth) {
            nextX = 0;
            addLine();
        }
    }

    private void requireNext(int x, int y) {
        if (x != nextX || y != nextLine) {
            throw new IllegalStateException("Pixels do not arrive in order");
        }
    }

    private void addLine() {
        if (direct && samples.length == line.length) {
            for (int i = 0; i < line.length; i++) {
                line[i] = samples[i] & 0xFF;
            }
        } else if (direct) { // 회색은 밝기 하나를 빨강·초록·파랑에 똑같이 쓴다
            for (int i = 0, at = 0; i < line.length; i += channels, at += channels - 2) {
                float gray = samples[at] & 0xFF;
                line[i] = gray;
                line[i + 1] = gray;
                line[i + 2] = gray;
                if (channels == 4) {
                    line[i + 3] = samples[at + 1] & 0xFF;
                }
            }
        } else {
            converter.drawImage(rawLine, 0, 0, null);
            for (int x = 0, i = 0; x < sourceWidth; x++, i += channels) {
                int color = colors[x];
                line[i] = color >> 16 & 0xFF;
                line[i + 1] = color >> 8 & 0xFF;
                line[i + 2] = color & 0xFF;
                if (channels == 4) {
                    line[i + 3] = color >>> 24;
                }
            }
        }
        if (alpha) { // 보이지 않는 픽셀의 색이 섞이지 않게 한다
            for (int i = 0; i < line.length; i += 4) {
                float opacity = line[i + 3] / 255f;
                line[i] *= opacity;
                line[i + 1] *= opacity;
                line[i + 2] *= opacity;
            }
        }
        for (int row = nextRow; row < down.first.length && down.first[row] <= nextLine; row++) {
            var weights = down.weights[row];
            int at = nextLine - down.first[row];
            var sum = rows[row % OPEN_ROWS];
            if (sum == null) {
                sum = new float[line.length];
                rows[row % OPEN_ROWS] = sum;
            }
            add(sum, line, weights[at]);
            if (at == weights.length - 1) {
                finishRow(row, sum);
                Arrays.fill(sum, 0);
                nextRow = row + 1;
            }
        }
        nextLine++;
    }

    private static void add(float[] sum, float[] line, float weight) {
        for (int i = 0; i < sum.length; i++) {
            sum[i] += line[i] * weight;
        }
    }

    /** 세로로 다 더한 줄을 가로로 줄여 결과에 쓴다 */
    private void finishRow(int row, float[] sum) {
        int at = row * across.first.length;
        for (int x = 0; x < across.first.length; x++) {
            var weights = across.weights[x];
            int i = across.first[x] * channels;
            float red = 0;
            float green = 0;
            float blue = 0;
            float fourth = 0;
            for (float weight : weights) {
                red += sum[i] * weight;
                green += sum[i + 1] * weight;
                blue += sum[i + 2] * weight;
                if (channels == 4) {
                    fourth += sum[i + 3] * weight;
                }
                i += channels;
            }
            float scale = !alpha ? 1 : toByte(fourth) == 0 ? 0 : 255f / fourth;
            resultPixels[at + x] = toByte(fourth) << 24 | toByte(red * scale) << 16 | toByte(green * scale) << 8 | toByte(blue * scale);
        }
    }

    private static int toByte(float value) {
        return value <= 0 ? 0 : value >= 255 ? 255 : (int) (value + 0.5f);
    }

    /** 목표 위치마다 반영할 원본 범위와 가중치 (합은 1) */
    private static final class Weights {
        final int[] first;
        final float[][] weights;

        Weights(int source, int target) {
            first = new int[target];
            weights = new float[target][];
            double ratio = (double) source / target;
            for (int i = 0; i < target; i++) {
                double center = (i + 0.5) * ratio - 0.5;
                int from = Math.max(0, (int) Math.floor(center - 2 * ratio) + 1);
                int to = Math.min(source - 1, (int) Math.ceil(center + 2 * ratio) - 1);
                double sum = 0;
                for (int j = from; j <= to; j++) {
                    sum += cubic((j - center) / ratio);
                }
                first[i] = from;
                weights[i] = new float[to - from + 1];
                for (int j = from; j <= to; j++) {
                    weights[i][j - from] = (float) (cubic((j - center) / ratio) / sum);
                }
            }
        }

        /** Catmull-Rom */
        private static double cubic(double distance) {
            double x = Math.abs(distance);
            if (x < 1) {
                return (1.5 * x - 2.5) * x * x + 1;
            }
            return x < 2 ? ((-0.5 * x + 2.5) * x - 4) * x + 2 : 0;
        }
    }
}
