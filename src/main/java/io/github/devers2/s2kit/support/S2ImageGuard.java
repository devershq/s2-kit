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

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import io.github.devers2.s2kit.S2KitMessages;

/**
 * Refuses image files that need far more memory or time than the image size they declare, before they are decoded
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 적힌 그림 크기에 비해 터무니없이 많은 메모리나 시간을 쓰게 만드는 파일을 풀기 전에 거절한다. {@link S2ImageUtil#MAX_PIXELS}만 지키면 되는 형식이
 * 대부분이지만, TIFF·BMP 는 백 바이트쯤 되는 파일로도 {@code OutOfMemoryError}가 나고 JPEG 는 1KB 로 CPU 를 15초쯤 붙든다.
 * <ul>
 * <li>TIFF: 조각(타일)의 크기, 표본당 비트 수, 안에 든 JPEG 의 크기를 그림 크기와 따로 적고, JDK 는 적힌 대로 메모리를 잡는다</li>
 * <li>BMP: JPEG·PNG 를 통째로 담을 수 있고, 그 크기는 BMP 에 적힌 크기와 상관없다</li>
 * <li>JPEG: 그림을 여러 겹(scan)으로 나눠 담을 수 있고, JDK 는 겹마다 그림 전체를 다시 내보낸다. 빈 겹 하나는 10바이트면 된다</li>
 * </ul>
 * <p>
 * ImageIO 를 부르기 전에 파일의 바이트만 보고 판단한다. JDK 가 읽는 값과 다른 값을 보면 소용없으므로, 태그를 고르는 규칙은 JDK 의 TIFF 읽기(17·21·25 가
 * 같음)를 그대로 따른다.
 * </p>
 */
final class S2ImageGuard {

    /** 그림보다 큰 조각도 이만큼은 괜찮다 (4096×4096, 화소당 4바이트) */
    private static final long SMALL_TILE = 64L << 20;
    /** 그림 전체의 메모리 상한. 가장 무거운 PNG(16비트 RGBA)가 화소 상한일 때와 같다 */
    private static final long MAX_BYTES = S2ImageUtil.MAX_PIXELS * 8;
    /** 화소 하나의 메모리 상한 (64비트 실수 RGBA) */
    private static final int MAX_PIXEL_BYTES = 32;
    /** 조각의 최대 너비. 팩스 압축은 한 줄에 화소마다 8바이트를 더 쓴다 (libpng 의 기본 상한과 같음) */
    private static final int MAX_WIDTH = 1_000_000;
    /** 파일의 같은 자리를 되풀이해 읽어도 되는 양. 정상 파일도 조각마다 JPEG 표(600바이트쯤)를 다시 읽는다 */
    private static final long MAX_REREAD = 256L << 20;
    /** JPEG 머리글을 이루는 조각은 스무 개 안팎이다. 끝없이 이어 붙인 파일에 시간을 쓰지 않게 한다 */
    private static final int MAX_SEGMENTS = 200;
    /** JPEG 가 가질 수 있는 같은 종류의 표 개수 */
    private static final int MAX_TABLES = 4;
    /** JPEG 의 겹 수. 점진식이라도 보통 10겹, 많아야 18겹(CMYK)이다 (안드로이드 등이 쓰는 Skia 도 100겹에서 그만 읽음) */
    private static final int MAX_SCANS = 100;
    /** 겹마다 내보내는 화소를 모두 더한 수. 가장 큰 그림이 20겹일 때와 같다 */
    private static final long MAX_SCANNED = S2ImageUtil.MAX_PIXELS * 20;

    /* TIFF 태그 */
    private static final int WIDTH = 256;
    private static final int HEIGHT = 257;
    private static final int BITS_PER_SAMPLE = 258;
    private static final int COMPRESSION = 259;
    private static final int STRIP_OFFSETS = 273;
    private static final int SAMPLES_PER_PIXEL = 277;
    private static final int ROWS_PER_STRIP = 278;
    private static final int STRIP_LENGTHS = 279;
    private static final int TILE_WIDTH = 322;
    private static final int TILE_HEIGHT = 323;
    private static final int TILE_OFFSETS = 324;
    private static final int TILE_LENGTHS = 325;
    private static final int JPEG_TABLES = 347;
    private static final int JPEG_OFFSET = 513;
    private static final int JPEG_LENGTH = 514;
    private static final int JPEG_Q_TABLES = 519;
    private static final int JPEG_DC_TABLES = 520;
    private static final int JPEG_AC_TABLES = 521;

    /* TIFF 자료형 */
    private static final int SHORT = 3;
    private static final int LONG = 4;
    private static final int UNDEFINED = 7;
    /** 자료형 1 ~ 13 의 바이트 수 */
    private static final int[] TYPE_SIZES = { 0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8, 4 };

    /* TIFF 압축 방식 */
    private static final int OLD_JPEG = 6;
    private static final int JPEG = 7;

    private final byte[] data;
    private final boolean little;
    /** 태그 → 항목의 위치 */
    private final Map<Integer, Integer> entries = new HashMap<>();
    private boolean hasUnknownType;
    /** JDK 가 파일에서 읽을 양 */
    private long reads;
    /** {@link #findImageData}가 마지막으로 찾은, 크기가 적힌 조각(SOF)의 위치 */
    private long frame;
    /** JPEG 의 겹마다 내보낼 화소를 모두 더한 수 */
    private long scanned;

    /** 태그가 없는 JPEG */
    private S2ImageGuard(byte[] data) {
        this.data = data;
        little = false;
    }

    /** TIFF 첫 그림의 태그를 읽는다. {@code unknownEntry} 는 모르는 자료형의 항목에서 건너뛸 바이트 수 */
    private S2ImageGuard(byte[] data, int unknownEntry) throws IOException {
        this.data = data;
        little = data[0] == 'I';
        var at = number(4, 4) + 2;
        var count = at <= data.length ? number(at - 2, 2) : 0;
        for (int i = 0; i < count && at + 12 <= data.length; i++) {
            var tag = (int) number(at, 2);
            var type = (int) number(at + 2, 2);
            if (type < 1 || type >= TYPE_SIZES.length) {
                hasUnknownType = true;
                at += unknownEntry;
                continue;
            }
            var size = number(at + 4, 4) * TYPE_SIZES[type];
            // 값이 파일 밖에 있거나 자료형이 맞지 않는 태그는 JDK 도 없는 것으로 친다
            if (size <= 4 || number(at + 8, 4) + size <= data.length) {
                addReads(size);
                if (isUsed(tag, type) && entries.put(tag, (int) at) != null) {
                    throw refused("TIFF tag " + tag + " appears twice");
                }
            }
            at += 12;
        }
    }

    /**
     * JPEG·TIFF·BMP 이면 풀어도 되는지 확인한다. 다른 형식은 그냥 지나간다.
     *
     * @param data 이미지 파일의 내용
     * @throws IOException 적힌 크기에 비해 메모리나 시간이 너무 많이 필요하거나, 구조가 어긋나 얼마나 필요한지 알 수 없을 때
     */
    static void check(byte[] data) throws IOException {
        if (data.length < 34) {
            return; // 어느 형식이든 머리글도 다 들어가지 않는다
        }
        var signature = S2ImageUtil.readInt(data, 0, 4, false);
        if (signature >> 16 == 0xFFD8) { // JDK 도 두 바이트만 본다. 그 뒤에 찌꺼기가 끼어 있어도 푼다
            var jpeg = new S2ImageGuard(data);
            // 머리글을 못 따라가면 가장 큰 그림으로 본다. 정상 파일은 그래도 겹 수가 넘지 않는다
            var pixels = jpeg.findImageData(0, data.length, 0xFFFF, 0xFFFF, false) < 0 ? S2ImageUtil.MAX_PIXELS
                    : jpeg.number(jpeg.frame + 5, 2) * jpeg.number(jpeg.frame + 7, 2);
            jpeg.addScans(0, data.length, Math.min(pixels, S2ImageUtil.MAX_PIXELS)); // 화소가 더 많은 그림은 부른 쪽이 거절한다
            if (jpeg.scanned == 0) {
                throw refused("the JPEG has no image"); // 이런 JPEG 뒤에 다른 JPEG 를 이어 붙이면 JDK 는 그것을 푼다
            }
        } else if (signature >> 16 == 0x424D) { // BM
            // 14: 머리글 크기(12 는 압축이 없는 옛 형식), 30: 압축 방식(4 는 JPEG, 5 는 PNG 를 담음)
            var compression = S2ImageUtil.readInt(data, 30, 4, true);
            if (S2ImageUtil.readInt(data, 14, 4, true) != 12 && (compression == 4 || compression == 5)) {
                throw refused("a BMP holding a JPEG or PNG is not supported");
            }
        } else if (signature == 0x49492A00 || signature == 0x4D4D002A) { // II*, MM*
            var tiff = new S2ImageGuard(data, 8); // JDK 는 모르는 자료형의 항목에서 8바이트만 건너뛰어 그 뒤를 어긋나게 읽는다
            tiff.checkSize();
            if (tiff.hasUnknownType) {
                new S2ImageGuard(data, 12).checkSize(); // JDK 가 바로잡아도 괜찮아야 한다
            }
        }
    }

    private static IOException refused(String reason) {
        return new S2LocalizedIOException("Cannot read the image: " + reason, S2KitMessages.key("s2kit.image.unreadable"));
    }

    /** 검사에 쓰는 태그인지. 자료형은 JDK 가 받아들이는 것만 */
    private static boolean isUsed(int tag, int type) {
        return switch (tag) {
            case WIDTH, HEIGHT, STRIP_OFFSETS, ROWS_PER_STRIP, STRIP_LENGTHS, TILE_WIDTH, TILE_HEIGHT, TILE_LENGTHS -> type == SHORT || type == LONG;
            case BITS_PER_SAMPLE, COMPRESSION, SAMPLES_PER_PIXEL -> type == SHORT;
            case TILE_OFFSETS, JPEG_OFFSET, JPEG_LENGTH, JPEG_Q_TABLES, JPEG_DC_TABLES, JPEG_AC_TABLES -> type == LONG;
            case JPEG_TABLES -> type == UNDEFINED;
            default -> false;
        };
    }

    /** 태그 값이나 조각이 모두 같은 자리를 가리키면 작은 파일도 몇 분씩 읽게 된다 */
    private void addReads(long bytes) throws IOException {
        reads += bytes;
        if (reads > data.length + MAX_REREAD) {
            throw refused("the TIFF reads the same data over and over");
        }
    }

    private void checkSize() throws IOException {
        var width = value(WIDTH, 0, 0);
        var height = value(HEIGHT, 0, 0);
        if (width < 1 || height < 1) {
            throw refused("the TIFF has no image size"); // JDK 는 안에 든 JPEG 의 크기를 대신 쓰기도 한다
        }
        // 채널 수가 없을 때 JDK 는 따로 둔 JPEG 머리글에서 찾고, 그것도 없으면 1 로 본다
        var samples = value(SAMPLES_PER_PIXEL, 0, entries.containsKey(JPEG_OFFSET) ? 4 : 1);
        var pixelBytes = pixelBytes(samples);
        if (width * height > S2ImageUtil.MAX_PIXELS || pixelBytes > MAX_PIXEL_BYTES || width * height * pixelBytes > MAX_BYTES) {
            throw new S2LocalizedIOException("Image resolution is too large: " + width + "x" + height + " (" + pixelBytes + " bytes per pixel, limit "
                    + S2ImageUtil.MAX_PIXELS + " pixels)", S2KitMessages.key("s2kit.image.tooLarge"));
        }

        // 너비가 적혀 있어야 타일이다. 스트립은 그림을 벗어난 만큼 잘라 읽지만 타일은 적힌 크기를 다 읽는다
        var tiled = entries.containsKey(TILE_WIDTH);
        var tileWidth = tiled ? value(TILE_WIDTH, 0, 0) : width;
        var tileHeight = value(TILE_HEIGHT, 0, value(ROWS_PER_STRIP, 0, height));
        if (!tiled) {
            tileHeight = Math.min(tileHeight, height);
        }
        if (tileWidth < 1 || tileHeight < 1) {
            throw refused("the TIFF tile size is 0");
        }
        // 타일은 16의 배수라 그림보다 조금 클 수 있다. 그림 밖도 다 풀므로 모두 더한 크기도 본다 (그림보다 크지 않은 타일이면 네 배를 넘지 않음)
        var unit = Math.max(4, pixelBytes); // 안에 든 JPEG 의 채널 수는 TIFF 에 적힌 것과 다를 수 있다
        var across = padded(width, tileWidth);
        var down = padded(height, tileHeight);
        if (tileWidth > MAX_WIDTH || tileWidth * tileHeight * unit > Math.max(padded(width, 16) * padded(height, 16) * unit, SMALL_TILE)
                || across * down * unit > 4 * Math.max(width * height * unit, SMALL_TILE)) {
            throw refused("TIFF tile " + tileWidth + "x" + tileHeight + " is too large for a " + width + "x" + height + " image");
        }
        // 채널을 나눠 담았으면 조각도 채널 수만큼 있다
        checkTiles(across / tileWidth * (down / tileHeight) * samples, padded(tileWidth, 16), padded(tileHeight, 16));
        if (value(COMPRESSION, 0, 1) == OLD_JPEG) {
            checkOldHeader(padded(width, 16), padded(height, 16));
        }
    }

    /** 풀었을 때 화소 하나가 차지하는 바이트 (8비트가 안 되는 것도 1바이트로 침) */
    private int pixelBytes(long samples) throws IOException {
        var each = count(BITS_PER_SAMPLE) == samples;
        var bytes = 0;
        for (int i = 0; i < samples && bytes <= MAX_PIXEL_BYTES; i++) {
            var bits = value(BITS_PER_SAMPLE, each ? i : 0, 1);
            if (bits > 16 && bits != 32 && bits != 64) {
                // JDK 는 이런 표본을 바꿀 표를 2의 거듭제곱 크기로 만든다 (30비트면 4GB)
                throw refused(bits + " bits per sample is not supported in TIFF");
            }
            bytes += bits <= 8 ? 1 : (int) (bits + 7) / 8;
        }
        return bytes;
    }

    /** 조각마다 읽을 양과 안에 든 JPEG 의 크기를 확인한다. JDK 는 조각이 아니라 JPEG 머리글에 적힌 크기로 메모리를 잡는다 */
    private void checkTiles(long tiles, long maxWidth, long maxHeight) throws IOException {
        var compression = value(COMPRESSION, 0, 1);
        long tables = 0;
        if (compression == JPEG && entries.containsKey(JPEG_TABLES)) {
            tables = count(JPEG_TABLES);
            checkTables(position(entries.get(JPEG_TABLES)), tables);
        } else if (compression == OLD_JPEG && isHeaderApart()) {
            tables = value(JPEG_LENGTH, 0, 0);
        }
        var offsets = first(TILE_OFFSETS, STRIP_OFFSETS, JPEG_OFFSET);
        var lengths = first(TILE_LENGTHS, STRIP_LENGTHS, JPEG_LENGTH);
        for (long i = 0; i < Math.min(tiles, count(offsets)); i++) {
            var from = value(offsets, i, 0);
            var length = value(lengths, i, 0);
            addReads(tables + length);
            // 옛 방식은 조각이 하나일 때만 그 안의 JPEG 를 그대로 푼다. 그 밖에는 따로 둔 머리글을 쓰고, 그것도 없으면 JDK 가 조각 크기로 만든다
            var whole = compression == OLD_JPEG && count(offsets) == 1 && isJpeg(from);
            var to = whole ? data.length : from + length;
            if ((compression == JPEG || whole) && findImageData(from, to, maxWidth, maxHeight, false) < 0) {
                throw refused("the JPEG in the TIFF is damaged or larger than its tile");
            }
            if (compression == JPEG || compression == OLD_JPEG) {
                addScans(from, to, maxWidth * maxHeight);
            }
        }
    }

    /** 옛 방식이 따로 둔 머리글과 표를 확인한다 */
    private void checkOldHeader(long maxWidth, long maxHeight) throws IOException {
        if (count(JPEG_Q_TABLES) > MAX_TABLES || count(JPEG_DC_TABLES) > MAX_TABLES || count(JPEG_AC_TABLES) > MAX_TABLES) {
            throw refused("the TIFF has too many JPEG tables"); // JDK 는 표를 있는 대로 이어 붙인다 (4바이트마다 4KB)
        }
        if (!entries.containsKey(JPEG_OFFSET)) {
            return;
        }
        var from = value(JPEG_OFFSET, 0, 0);
        var to = from + value(JPEG_LENGTH, 0, 0);
        var tiles = first(TILE_OFFSETS, STRIP_OFFSETS, JPEG_OFFSET);
        var firstTile = value(tiles, 0, 0);
        if (isHeaderApart()) {
            // JDK 는 처음 나온 FFC0 뒤를 조각 크기로 덮어쓴다 (없으면 만들어 붙임)
            if (number(to - 2, 2, false) == 0xFFD9) {
                to -= 2;
            }
            var found = findImageData(from, to, maxWidth, maxHeight, true);
            if (found >= 0 && found < to && found + 2 + number(found + 2, 2, false) != to) {
                found = -1; // 뒤에 조각이 바로 붙으므로, 그림 데이터가 시작되는 곳에서 끝나야 한다
            }
            var overwritten = from;
            while (overwritten < to && (overwritten + 2 > to || number(overwritten, 2, false) != 0xFFC0)) {
                overwritten++;
            }
            if (found < 0 || overwritten != (frame < 0 ? to : frame)) {
                throw refused("the JPEG header of the TIFF is damaged");
            }
        } else if (count(tiles) == 1 && (!entries.containsKey(JPEG_LENGTH) || from < firstTile && firstTile < to)) {
            // 조각을 품은 온전한 JPEG: 그 자리부터 그대로 푼다. 이 밖에는 쓰지 않는다
            if (findImageData(from, data.length, maxWidth, maxHeight, false) < 0) {
                throw refused("the JPEG in the TIFF is damaged or larger than the image");
            }
            addScans(from, data.length, maxWidth * maxHeight);
        }
    }

    /** 옛 방식의 머리글이 조각 앞에 따로 있는지. JDK 는 이것을 조각마다 앞에 붙인다 */
    private boolean isHeaderApart() {
        var length = value(JPEG_LENGTH, 0, 0);
        var firstTile = value(first(TILE_OFFSETS, STRIP_OFFSETS, JPEG_OFFSET), 0, 0);
        return length >= 2 && value(JPEG_OFFSET, 0, data.length) + length <= Math.min(firstTile, data.length);
    }

    /** 이 범위의 JPEG 를 풀 때 겹마다 내보낼 화소를 더한다 */
    private void addScans(long from, long to, long pixels) throws IOException {
        var scans = from < data.length ? S2ImageShrinker.countScans(data, (int) from, (int) Math.min(to, data.length)) : 0;
        scanned += scans * pixels;
        if (scans > MAX_SCANS || scanned > MAX_SCANNED) {
            throw refused("the JPEG has too many scans (" + scans + ")");
        }
    }

    /** 따로 둔 표가 온전한 JPEG 조각으로만 돼 있는지 확인한다. 끝이 잘려 있으면 뒤에 붙는 내용과 이어져 다른 크기로 읽힌다 */
    private void checkTables(long from, long length) throws IOException {
        var to = from + length;
        for (long at = to - 2; at > from; at--) { // JDK 는 마지막 끝 표시(FFD9) 앞까지만 쓴다
            if (number(at, 2, false) == 0xFFD9) {
                to = at;
                break;
            }
        }
        if (findImageData(from, to, 0, 0, true) != to) {
            throw refused("the JPEG tables of the TIFF are damaged");
        }
    }

    /**
     * JPEG 머리글을 따라가 그림 데이터가 시작되는 곳(SOS)을 찾는다.
     *
     * @param maxWidth   적혀 있어도 되는 최대 너비 (0 이면 크기가 적힌 조각이 없어야 함)
     * @param headerOnly 그림 데이터가 없이 {@code to} 에서 딱 끝나도 됨
     * @return 찾은 위치. 구조가 어긋났거나 크기가 넘으면 -1
     */
    private long findImageData(long from, long to, long maxWidth, long maxHeight, boolean headerOnly) {
        var end = Math.min(to, data.length);
        var at = from + (isJpeg(from) ? 2 : 0);
        frame = -1;
        for (int i = 0; i < MAX_SEGMENTS; i++) {
            while (at + 1 < end && data[(int) at] == (byte) 0xFF && marker(at) == 0xFF) {
                at++; // 채움 바이트
            }
            if (headerOnly && at == end) {
                return at;
            }
            if (at + 4 > end || data[(int) at] != (byte) 0xFF) {
                return -1;
            }
            var marker = marker(at);
            var next = at + 2 + number(at + 2, 2, false);
            if (next < at + 4 || next > end) {
                return -1;
            }
            if (marker == 0xDA) {
                return frame >= 0 ? at : -1;
            }
            if (!S2ImageShrinker.hasLength(marker)) {
                return -1; // 머리글에는 나오지 않는다
            }
            if (marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                if (frame >= 0 || next < at + 9 || number(at + 5, 2, false) > maxHeight || number(at + 7, 2, false) > maxWidth) {
                    return -1;
                }
                frame = at;
            }
            at = next;
        }
        return -1;
    }

    private int marker(long at) {
        return data[(int) at + 1] & 0xFF;
    }

    private boolean isJpeg(long at) {
        return at + 2 <= data.length && number(at, 2, false) == 0xFFD8;
    }

    /** 앞에 적은 태그부터 있는 것을 고른다 */
    private int first(int... tags) {
        for (int tag : tags) {
            if (entries.containsKey(tag)) {
                return tag;
            }
        }
        return tags[0];
    }

    private long count(int tag) {
        var entry = entries.get(tag);
        return entry == null ? 0 : number(entry + 4L, 4);
    }

    /** 태그의 {@code index} 번째 정수. 없으면 {@code missing} */
    private long value(int tag, long index, long missing) {
        if (index >= count(tag)) {
            return missing;
        }
        int entry = entries.get(tag);
        var size = TYPE_SIZES[(int) number(entry + 2L, 2)];
        return number(position(entry) + index * size, size);
    }

    /** 태그 값의 위치. 4바이트까지는 항목 안에, 더 크면 적힌 자리에 있다 */
    private long position(int entry) {
        return number(entry + 4L, 4) * TYPE_SIZES[(int) number(entry + 2L, 2)] <= 4 ? entry + 8L : number(entry + 8L, 4);
    }

    private long number(long at, int size) {
        return number(at, size, little);
    }

    private long number(long at, int size, boolean littleEndian) {
        return S2ImageUtil.readInt(data, (int) at, size, littleEndian);
    }

    /** {@code unit} 의 배수로 올림 */
    private static long padded(long length, long unit) {
        return (length + unit - 1) / unit * unit;
    }
}
