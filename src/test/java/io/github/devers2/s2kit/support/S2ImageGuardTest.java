package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.Deflater;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.devers2.s2util.exception.S2RuntimeException;

/**
 * Image files that make the JDK use far more memory or time than their image size are refused; ordinary files keep working.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 그림 크기에 비해 메모리나 시간을 훨씬 많이 쓰게 하는 파일은 풀기 전에 거절하고, 보통 파일은 그대로 읽는지 확인합니다.
 */
class S2ImageGuardTest {

    /** TIFF 의 태그 하나. 값이 {@code null} 이면 파일의 8번째 바이트부터를 가리킨다 */
    private record Tag(int id, int type, int count, byte[] value) {
    }

    private static final Tag[] RGB_10X10 = { longs(256, 10), longs(257, 10), shorts(258, 8, 8, 8), shorts(259, 8), shorts(262, 2), shorts(277, 3) };
    private static final byte[] ZEROS = deflate(new byte[100]);

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static Tag shorts(int id, int... values) {
        var buffer = buffer(values.length * 2);
        Arrays.stream(values).forEach(value -> buffer.putShort((short) value));
        return new Tag(id, 3, values.length, buffer.array());
    }

    private static Tag longs(int id, long... values) {
        var buffer = buffer(values.length * 4);
        Arrays.stream(values).forEach(value -> buffer.putInt((int) value));
        return new Tag(id, 4, values.length, buffer.array());
    }

    private static long[] same(int count, long value) {
        var values = new long[count];
        Arrays.fill(values, value);
        return values;
    }

    private static Tag[] with(Tag[] tags, Tag... more) {
        return Stream.concat(Arrays.stream(tags), Arrays.stream(more)).toArray(Tag[]::new);
    }

    /** {@code data} 를 8번째 바이트부터 넣고 태그를 준 순서대로 적은 TIFF */
    private static byte[] tiff(byte[] data, Tag... tags) {
        var values = new ByteArrayOutputStream();
        var list = buffer(2 + 12 * tags.length + 4).putShort((short) tags.length);
        for (var tag : tags) {
            list.putShort((short) tag.id).putShort((short) tag.type);
            if (tag.type > 13 || tag.type < 1) {
                list.put(Arrays.copyOf(tag.value, 8)); // 모르는 자료형: 개수와 값 자리를 그대로 채운다
            } else if (tag.value == null) {
                list.putInt(tag.count).putInt(8); // data 를 그대로 가리킴
            } else if (tag.value.length > 4) {
                list.putInt(tag.count).putInt(8 + data.length + values.size());
                values.writeBytes(tag.value);
            } else {
                list.putInt(tag.count).put(Arrays.copyOf(tag.value, 4));
            }
        }
        var header = buffer(8).put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(8 + data.length + values.size());
        return join(header.array(), data, values.toByteArray(), list.array());
    }

    private static byte[] join(byte[]... parts) {
        var out = new ByteArrayOutputStream();
        Arrays.stream(parts).forEach(out::writeBytes);
        return out.toByteArray();
    }

    private static byte[] deflate(byte[] data) {
        var deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        var out = new byte[data.length + 100];
        var length = deflater.deflate(out);
        deflater.end();
        return Arrays.copyOf(out, length);
    }

    private static BufferedImage picture(int width, int height, int type) {
        var image = new BufferedImage(width, height, type);
        var graphics = image.createGraphics();
        graphics.setPaint(new GradientPaint(0, 0, Color.ORANGE, width, height, Color.BLUE));
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return image;
    }

    private static byte[] jpeg(BufferedImage image, boolean progressive) throws IOException {
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var out = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(out)) {
            var param = writer.getDefaultWriteParam();
            param.setProgressiveMode(progressive ? ImageWriteParam.MODE_DEFAULT : ImageWriteParam.MODE_DISABLED);
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    /** JPEG 에서 표시가 {@code marker} 인 조각의 시작 */
    private static int segment(byte[] jpeg, int marker) {
        var at = 2;
        while ((jpeg[at + 1] & 0xFF) != marker) {
            at += 2 + ByteBuffer.wrap(jpeg).getShort(at + 2);
        }
        return at;
    }

    /** 내용은 두고 머리글에 적힌 크기만 바꾼 JPEG */
    private static byte[] claim(byte[] jpeg, int frameMarker, int width, int height) {
        var changed = jpeg.clone();
        ByteBuffer.wrap(changed).putShort(segment(jpeg, frameMarker) + 5, (short) height).putShort(segment(jpeg, frameMarker) + 7, (short) width);
        return changed;
    }

    /** 빈 겹(scan)을 되풀이한 JPEG. 겹 하나는 10바이트다 */
    static byte[] layered(int width, int height, int scans) throws IOException {
        var jpeg = claim(jpeg(picture(16, 16, BufferedImage.TYPE_INT_RGB), false), 0xC0, width, height);
        var out = buffer(segment(jpeg, 0xDA) + 10 * scans + 2).put(jpeg, 0, segment(jpeg, 0xDA));
        for (int i = 0; i < scans; i++) {
            out.put(new byte[] { -1, -38, 0, 8, 1, 1, 0, 0, 63, 0 });
        }
        return out.put((byte) 0xFF).put((byte) 0xD9).array();
    }

    private static byte[] bmp(int bits, int compression, int imageSize, int colorsUsed, byte[] data) {
        var header = buffer(54).put((byte) 'B').put((byte) 'M').putInt(54 + data.length).putInt(0).putInt(54).putInt(40).putInt(16).putInt(16)
                .putShort((short) 1).putShort((short) bits).putInt(compression).putInt(imageSize).putInt(0).putInt(0).putInt(colorsUsed).putInt(0);
        return join(header.array(), data);
    }

    private static Tag[] jpegTiff(int compression, int width, int height) {
        return new Tag[] { longs(256, width), longs(257, height), shorts(258, 8, 8, 8), shorts(259, compression), shorts(262, 6), shorts(277, 3) };
    }

    /** 검사가 없으면 JDK 가 수백 MB ~ 수 GB 를 잡거나 몇 초 넘게 걸리는 파일 (대부분 1KB 이하). 검사마다 그것만이 막는 파일이 하나는 있다 */
    static Stream<Arguments> dangerous() throws IOException {
        var all = new LinkedHashMap<String, byte[]>();
        long size = ZEROS.length;
        all.put("그림보다 훨씬 큰 타일", tiff(ZEROS, with(RGB_10X10, longs(322, 7000), longs(323, 7000), longs(324, 8), longs(325, size))));
        all.put("같은 태그를 두 번 적어 작은 타일로 보이게 함",
                tiff(ZEROS, with(RGB_10X10, longs(322, 16), longs(322, 20000), longs(323, 20000), longs(324, 8), longs(325, size))));
        all.put("JDK 가 무시하는 자료형으로 작은 타일로 보이게 함",
                tiff(ZEROS, with(RGB_10X10, longs(278, 20000), longs(322, 20000), new Tag(323, 1, 1, new byte[] { 16 }), longs(324, 8), longs(325, size))));
        // JDK 는 모르는 자료형의 항목에서 12가 아니라 8바이트만 건너뛴다. 그 틈에 타일 너비를 숨긴다
        var hidden = buffer(8).putInt(0).putShort((short) 322).putShort((short) 4).array();
        all.put("어긋나게 읽히는 자리에 타일 너비를 숨김", tiff(ZEROS, with(RGB_10X10, longs(323, 20000), longs(324, 8), longs(325, size),
                new Tag(60000, 99, 0, hidden), new Tag(1, 0, 0, buffer(8).putInt(20000).array()))));
        Tag[] fax = { shorts(258, 1), shorts(259, 4), shorts(262, 0), shorts(277, 1) };
        all.put("너비가 1억인 팩스 압축 그림", tiff(ZEROS, with(fax, longs(256, 100_000_000), longs(257, 1), longs(273, 8), longs(278, 1), longs(279, size))));
        all.put("너비가 1억인 팩스 압축 타일",
                tiff(ZEROS, with(fax, longs(256, 10), longs(257, 10), longs(322, 100_000_000), longs(323, 1), longs(324, 8), longs(325, size))));
        all.put("30비트 표본", tiff(new byte[1200], longs(256, 10), longs(257, 10), shorts(258, 30, 30, 30), shorts(259, 1), shorts(262, 2),
                shorts(277, 3), longs(273, 8), longs(278, 10), longs(279, 1125)));
        var bits = new int[1024];
        Arrays.fill(bits, 64);
        all.put("64비트 채널 1024개", tiff(ZEROS, longs(256, 900), longs(257, 900), shorts(258, bits), shorts(259, 8), shorts(262, 1), shorts(277, 1024),
                longs(273, 8), longs(278, 900), longs(279, size)));
        all.put("64비트 실수 RGBA 6700만 화소", tiff(ZEROS, longs(256, 8192), longs(257, 8192), shorts(258, 64, 64, 64, 64), shorts(259, 8), shorts(262, 2),
                shorts(277, 4), shorts(339, 3, 3, 3, 3), longs(273, 8), longs(278, 8192), longs(279, size)));

        // 안에 든 JPEG 가 TIFF 에 적힌 크기보다 훨씬 큼
        var huge = claim(jpeg(picture(16, 16, BufferedImage.TYPE_INT_RGB), true), 0xC2, 20000, 20000);
        Tag[] strip = { longs(273, 8), longs(278, 16), longs(279, huge.length) };
        all.put("안에 든 JPEG 가 큼", tiff(huge, with(jpegTiff(7, 16, 16), strip)));
        all.put("옛 방식으로 든 JPEG 가 큼", tiff(huge, with(jpegTiff(6, 16, 16), strip)));
        var cut = segment(huge, 0xC2) + 5;
        var rest = Arrays.copyOfRange(huge, cut, huge.length);
        all.put("JPEG 크기를 표와 조각에 나눠 적음", tiff(rest, with(jpegTiff(7, 16, 16), new Tag(347, 7, cut, Arrays.copyOf(huge, cut)), longs(273, 8),
                longs(278, 16), longs(279, rest.length))));
        var small = jpeg(picture(16, 16, BufferedImage.TYPE_INT_RGB), false);
        // 표의 끝에 길이만 적은 주석을 두면, 뒤에 붙는 조각의 머리글이 주석으로 읽히고 그 뒤의 큰 JPEG 가 풀린다
        var swallow = buffer(6).order(ByteOrder.BIG_ENDIAN).putInt(0xFFD8FFFE).putShort((short) small.length).array();
        var both = join(small, Arrays.copyOfRange(huge, 2, huge.length));
        all.put("JPEG 표가 조각의 머리글을 삼킴", tiff(both, with(jpegTiff(7, 16, 16), new Tag(347, 7, swallow.length, swallow), longs(273, 8),
                longs(278, 16), longs(279, both.length))));
        all.put("옛 방식으로 따로 가리킨 JPEG 가 큼", tiff(huge, with(jpegTiff(6, 16, 16), longs(273, 100), longs(278, 16), longs(279, 64), longs(513, 8))));
        // JDK 는 머리글에서 처음 나온 FFC0 뒤를 조각 크기로 덮어쓴다. 그 자리가 주석이면 한 줄짜리 조각마다 그림 전체를 푼다 (점진식 JPEG)
        var comment = new byte[] { -1, -40, -1, -2, 0, 13, -1, -64, 0, 17, 8, 0, 16, 0, 16, 3, 0 };
        var gray = jpeg(picture(16, 16, BufferedImage.TYPE_BYTE_GRAY), true);
        var header = join(comment, Arrays.copyOfRange(claim(gray, 0xC2, 4096, 4096), 2, segment(gray, 0xDA)));
        var scans = Arrays.copyOfRange(gray, segment(gray, 0xDA), gray.length - 2);
        all.put("옛 방식 머리글의 주석에 가짜 크기를 적음", tiff(join(header, scans), longs(256, 4096), longs(257, 4096), shorts(258, 8), shorts(259, 6),
                shorts(262, 1), shorts(277, 1), longs(273, same(4096, 8 + header.length)), longs(278, 1), longs(279, same(4096, scans.length)),
                longs(513, 8), longs(514, header.length)));

        // 크기나 채널 수를 적지 않으면 JDK 는 따로 가리킨 JPEG 의 것을 쓴다
        var claimed = claim(small, 0xC0, 10000, 10000);
        Tag[] doubles = { shorts(258, 64), shorts(259, 8), shorts(262, 2), shorts(339, 3), longs(513, 8) };
        all.put("그림 크기를 빼고 JPEG 의 크기를 쓰게 함", tiff(claimed, with(doubles, shorts(277, 4), longs(322, 1024), longs(323, 1024),
                longs(324, same(100, 8)), longs(325, same(100, 50)))));
        all.put("채널 수를 빼고 JPEG 의 채널 수를 쓰게 함", tiff(small, with(doubles, longs(256, 10000), longs(257, 10000), longs(273, 8), longs(278, 10000),
                longs(279, 50))));

        // JDK 는 겹마다 그림 전체를 다시 내보낸다
        all.put("빈 겹이 60개인 1억 화소 JPEG", layered(10_000, 10_000, 60));
        all.put("빈 겹이 50만 개인 작은 JPEG", layered(16, 16, 500_000));
        var layers = layered(4000, 4000, 300);
        var top = segment(layers, 0xDA);
        // JDK 는 앞의 두 바이트만 보고 JPEG 로 알고 찌꺼기는 건너뛴다. 그림이 없는 JPEG 가 앞에 있으면 그다음 것을 푼다
        all.put("JPEG 의 시작 표시 뒤에 찌꺼기를 끼움", join(new byte[] { -1, -40, 0 }, Arrays.copyOfRange(layers, 2, layers.length)));
        all.put("그림이 없는 JPEG 뒤에 이어 붙임", join(new byte[] { -1, -40, -1, -39 }, layers));
        // JDK 는 모르는 표시를 만나면 그 2바이트만 버린다. 길이가 적힌 조각으로 보고 건너뛰면 그 뒤를 못 본다
        all.put("모르는 표시 뒤에 겹을 숨김", join(Arrays.copyOf(layers, top + 10), new byte[] { -1, 2 }, Arrays.copyOfRange(layers, top + 10, layers.length)));
        var unknown = buffer(6).order(ByteOrder.BIG_ENDIAN).putInt(0xFFD8FFF0).putShort((short) huge.length).array();
        var inside = join(unknown, Arrays.copyOfRange(huge, 2, huge.length), Arrays.copyOfRange(small, 2, small.length));
        all.put("TIFF 에 든 JPEG 의 모르는 표시 뒤에 큰 그림을 숨김", tiff(inside, with(jpegTiff(7, 16, 16), longs(273, 8), longs(278, 16), longs(279, inside.length))));
        all.put("TIFF 에 든 JPEG 의 겹이 많음", tiff(layers, with(jpegTiff(7, 4000, 4000), longs(273, 8), longs(278, 4000), longs(279, layers.length))));
        all.put("옛 방식 조각의 겹이 많음", tiff(layers, with(jpegTiff(6, 4000, 4000), longs(273, 8 + top), longs(278, 4000), longs(279, layers.length - top),
                longs(513, 8), longs(514, top))));
        var above = Arrays.copyOf(layers, layers.length - 2);
        all.put("옛 방식 머리글에 겹을 숨김", tiff(join(above, new byte[64]), with(jpegTiff(6, 4000, 4000), longs(273, 8 + above.length), longs(278, 4000),
                longs(279, 64), longs(513, 8), longs(514, above.length))));
        all.put("옛 방식으로 따로 가리킨 JPEG 의 겹이 많음", tiff(layers, with(jpegTiff(6, 4000, 4000), longs(273, 100), longs(278, 4000), longs(279, 64),
                longs(513, 8))));

        // 작은 파일로 같은 자리를 되풀이해 읽거나, 그림 밖을 한없이 풀게 함
        var table = new byte[4096];
        Arrays.fill(table, 0, 16, (byte) 255);
        all.put("옛 방식 표를 10만 번 이어 붙임", tiff(table, with(jpegTiff(6, 16, 16), longs(273, 8), longs(278, 16), longs(279, 64), longs(519, 8),
                longs(520, same(100_000, 8)), longs(521, 8))));
        var megabyte = Arrays.copyOf(ZEROS, 1_000_000);
        Tag[] plain = { shorts(258, 8), shorts(259, 8), shorts(262, 1), shorts(277, 1) };
        all.put("조각 4만 개가 같은 1MB 를 읽음", tiff(megabyte, with(plain, longs(256, 3200), longs(257, 3200), longs(322, 16), longs(323, 16),
                longs(324, same(40_000, 8)), longs(325, same(40_000, megabyte.length)))));
        var profiles = new Tag[60_000];
        Arrays.fill(profiles, new Tag(34675, 7, megabyte.length, null));
        all.put("같은 태그 6만 개가 같은 1MB 를 읽음", tiff(megabyte, with(RGB_10X10, with(new Tag[] { longs(273, 8), longs(278, 10), longs(279, size) }, profiles))));
        all.put("너비 1인 긴 그림에 넓은 타일", tiff(ZEROS, with(plain, longs(256, 1), longs(257, 20_000_000), longs(322, 4096), longs(323, 4096),
                longs(324, same(5000, 8)), longs(325, same(5000, size)))));

        all.put("JPEG 를 담은 BMP", bmp(0, 4, huge.length, 0, huge));
        all.put("2GB 를 담았다고 적은 BMP", bmp(0, 5, Integer.MAX_VALUE - 8, 0, huge));
        return all.entrySet().stream().map(entry -> Arguments.of(entry.getKey(), entry.getValue()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dangerous")
    void 메모리나_시간을_터무니없이_쓰게_하는_파일은_풀기_전에_거절한다(String name, byte[] image) {
        assertThrows(S2LocalizedIOException.class, () -> S2ImageGuard.check(image));
        assertThrows(S2RuntimeException.class, () -> S2ImageUtil.reencodeToFit(image, 100, 100), "이미지 변환");
        assertThrows(IOException.class, () -> S2PdfEngine.withImageReader(image, reader -> reader.read(0)), "PDF 변환");
    }

    @Test
    void JDK_가_쓰는_TIFF_는_모두_그대로_읽는다() throws IOException {
        var writer = ImageIO.getImageWritersByFormatName("tiff").next();
        var types = List.of(BufferedImage.TYPE_BYTE_BINARY, BufferedImage.TYPE_BYTE_GRAY, BufferedImage.TYPE_USHORT_GRAY, BufferedImage.TYPE_INT_RGB,
                BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_BYTE_INDEXED);
        var read = 0;
        for (String compression : writer.getDefaultWriteParam().getCompressionTypes()) {
            if (compression.equalsIgnoreCase("EXIF JPEG")) {
                continue; // EXIF 안의 미리 보기용이라 TIFF 에 꼭 있어야 하는 그림 크기가 없다
            }
            for (int type : types) {
                for (int[] tile : new int[][] { { 90, 1 }, { 32, 16 }, { 512, 512 } }) {
                    var out = new ByteArrayOutputStream();
                    var param = writer.getDefaultWriteParam();
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionType(compression);
                    param.setTilingMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setTiling(tile[0], tile[1], 0, 0);
                    try (var output = ImageIO.createImageOutputStream(out)) {
                        writer.setOutput(output);
                        writer.write(null, new IIOImage(picture(90, 70, type), null, null), param);
                    } catch (IOException | RuntimeException e) {
                        continue; // 이 압축 방식으로는 못 쓰는 그림 (팩스 압축과 색 그림 등)
                    }
                    assertDoesNotThrow(() -> S2ImageGuard.check(out.toByteArray()), compression + ", 그림 형식 " + type + ", 조각 " + tile[0] + "x" + tile[1]);
                    read++;
                }
            }
        }
        writer.dispose();
        assertTrue(read > 80, "확인한 파일 " + read + "개");
    }

    @Test
    void 옛_방식으로_JPEG_를_담은_TIFF_도_그대로_읽는다() throws IOException {
        var picture = picture(160, 96, BufferedImage.TYPE_BYTE_GRAY);
        var whole = jpeg(picture, false);
        var scan = segment(whole, 0xDA);
        var body = scan + 2 + ByteBuffer.wrap(whole).getShort(scan + 2);
        Tag[] tags = { longs(256, 160), longs(257, 96), shorts(258, 8), shorts(259, 6), shorts(262, 1), shorts(277, 1) };
        var files = new LinkedHashMap<String, byte[]>();
        files.put("조각이 JPEG", tiff(whole, with(tags, longs(273, 8), longs(278, 96), longs(279, whole.length))));
        files.put("JPEG 전체와 그 안의 조각을 가리킴", tiff(whole, with(tags, longs(273, 8 + body), longs(278, 96), longs(279, whole.length - body - 2),
                longs(513, 8), longs(514, whole.length))));

        // 띠 두 개를 따로 압축하고 머리글이나 표는 앞에 한 번만 둔다
        var top = jpeg(picture.getSubimage(0, 0, 160, 48), false);
        var bottom = jpeg(picture.getSubimage(0, 48, 160, 48), false);
        var header = Arrays.copyOf(claim(top, 0xC0, 160, 96), scan);
        var first = Arrays.copyOfRange(top, body, top.length - 2);
        var second = Arrays.copyOfRange(bottom, body, bottom.length - 2);
        long start = 8 + header.length;
        Tag[] strips = { longs(273, start, start + first.length), longs(278, 48), longs(279, first.length, second.length) };
        files.put("머리글을 앞에 따로 둠", tiff(join(header, first, second), with(with(tags, strips), longs(513, 8), longs(514, header.length))));
        // 표의 내용은 조각의 시작(FF, 표시, 길이, 번호) 5바이트 뒤, TIFF 에서는 거기에 8을 더한 자리다
        var dc = segment(top, 0xC4);
        var ac = dc + 2 + ByteBuffer.wrap(top).getShort(dc + 2);
        Tag[] tables = { longs(519, segment(top, 0xDB) + 13), longs(520, dc + 13), longs(521, ac + 13) };
        files.put("표의 위치만 적음", tiff(join(header, first, second), with(with(tags, strips), with(tables, longs(513, 0), longs(514, 0)))));
        files.put("표의 위치와 JPEG 전체 길이를 적음", tiff(join(header, first, second), with(with(tags, strips), with(tables, longs(513, 8),
                longs(514, header.length + first.length + second.length)))));

        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            var result = ImageIO.read(new ByteArrayInputStream(S2ImageUtil.reencodeToFit(file.getValue(), 200, 200)));
            for (int[] at : new int[][] { { 5, 5 }, { 80, 40 }, { 80, 56 }, { 150, 90 } }) {
                assertEquals(new Color(picture.getRGB(at[0], at[1])).getRed(), new Color(result.getRGB(at[0], at[1])).getRed(), 6, file.getKey());
            }
        }
    }

    @Test
    void 큰_스캔과_조금_특이한_정상_파일도_막지_않는다() throws IOException {
        // A3 를 600dpi 로 스캔한 컬러 TIFF. 복합기는 한 장을 JPEG 하나로 담는다
        var scan = claim(jpeg(picture(16, 16, BufferedImage.TYPE_INT_RGB), false), 0xC0, 7016, 9921);
        var a3 = tiff(scan, with(jpegTiff(7, 7016, 9921), longs(273, 8), longs(278, 0xFFFFFFFFL), longs(279, scan.length)));
        assertDoesNotThrow(() -> S2ImageGuard.check(a3));
        // 그림보다 큰 타일은 흔하다
        var tile = deflate(new byte[1024 * 1024 * 3]);
        var small = tiff(tile, with(RGB_10X10, longs(322, 1024), longs(323, 1024), longs(324, 8), longs(325, tile.length)));
        assertEquals(10, ImageIO.read(new ByteArrayInputStream(S2ImageUtil.reencodeToFit(small, 100, 100))).getWidth());
        // JDK 가 무시하는 태그: 모르는 자료형, 파일 밖의 값
        var ignored = tiff(ZEROS, with(RGB_10X10, longs(273, 8), longs(278, 10), longs(279, ZEROS.length), new Tag(347, 7, 500_000_000, null),
                new Tag(60000, 99, 0, new byte[8])));
        assertEquals(10, ImageIO.read(new ByteArrayInputStream(S2ImageUtil.reencodeToFit(ignored, 100, 100))).getWidth());
        // 점진식 JPEG: 가장 많은 것이 18겹(CMYK)이다. 화소가 너무 많은 것은 여기서 막지 않는다 (해상도가 너무 크다고 따로 알려 줌)
        for (var jpeg : List.of(layered(10_000, 10_000, 18), layered(4000, 5000, 100), layered(60_000, 60_000, 18))) {
            assertDoesNotThrow(() -> S2ImageGuard.check(jpeg));
        }
        // 보통 BMP
        var bmp = new ByteArrayOutputStream();
        ImageIO.write(picture(30, 20, BufferedImage.TYPE_INT_RGB), "bmp", bmp);
        assertEquals(30, ImageIO.read(new ByteArrayInputStream(S2ImageUtil.reencodeToFit(bmp.toByteArray(), 100, 100))).getWidth());
    }

    @Test
    void 깨진_파일은_배열_범위_같은_예외_대신_읽을_수_없는_이미지로_끝난다() {
        var files = new ArrayList<byte[]>();
        files.add(bmp(32, 3, 0, 0x60000000, new byte[2000])); // 색상표 크기가 음수가 됨
        files.add(tiff(ZEROS, longs(256, 10), longs(257, 10), shorts(258, 0), shorts(277, 1), longs(273, 8), longs(278, 10), longs(279, 50))); // 0비트
        for (byte[] file : files) {
            assertThrows(S2RuntimeException.class, () -> S2ImageUtil.reencodeToFit(file, 100, 100));
            assertThrows(S2LocalizedIOException.class, () -> S2PdfEngine.withImageReader(file, reader -> reader.read(0)));
        }
    }
}
