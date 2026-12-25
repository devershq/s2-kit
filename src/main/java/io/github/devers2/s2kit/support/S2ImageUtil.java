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

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.color.ColorSpace;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.ImageInputStreamImpl;

import io.github.devers2.s2kit.S2KitMessages;
import io.github.devers2.s2util.exception.S2RuntimeException;
import io.github.devers2.s2kit.file.S2File;

/**
 * s2's utilities
 * <p>
 * 이미지 크기·형식 변환. 실패하면 null 이나 빈 문자열을 돌려주지 않고 원인을 담은 {@link S2RuntimeException}을 던진다.
 * </p>
 *
 * @author devers2
 * @version 2.0
 * @since 2025. 03. 07.
 */
public class S2ImageUtil {

    /**
     * Largest image (width × height) decoded, so a small file declaring a huge size cannot exhaust memory (100 megapixels,
     * about 400MB as ARGB) | 디코딩할 최대 픽셀 수. 작은 파일이 거대한 해상도를 선언해 메모리를 고갈시키지 못하도록 함 (1억 픽셀, ARGB 약 400MB)
     */
    public static final long MAX_PIXELS = 100_000_000L;

    /** 한 줄씩 줄일 수 없는 그림을 건너뛰지 않고 모두 풀어도 되는 최대 픽셀 수 (1200만 화소 사진 4032×3024 까지) */
    static final long MAX_DETAIL_PIXELS = 12_600_000L;

    private S2ImageUtil() {
    }

    /**
     * 이미지를 변경한다.(속도 개선을 위해 이미지 리사이즈와 포맷 변경을 동시에 처리)
     *
     * @param sourceFile           기존 파일
     * @param maxWidth             최대 너비(null: 기존 파일 너비 유지)
     * @param maxHeight            최대 높이(null: 기존 파일 높이 유지)
     * @param isFixedRate          가로세로 비율고정 여부(true: 비율 유지, false: 너비·높이를 각각 제한)
     * @param maxSize              최대 파일 용량
     * @param maxSizeOverExtension 최대 파일 용량 초과 시 변환할 확장자
     * @param newFileExtension     변경할 확장자(null: 기존 파일 확장자 유지, not null: 확장자 변경(maxSizeOverExtension 보다
     *                             우선))
     * @param newFilePath          변경할 파일 경로(null: 기존 파일 경로)
     * @param newFileName          변경할 확장자 포함 파일명(null: 기존 확장자 포함 파일명)
     * @param isSourceFileDelete   기존 파일 삭제 여부 (결과 파일이 원본과 다를 때 저장 후 바로 삭제)
     * @return 결과 정보
     * @throws S2RuntimeException 원본이 없거나 이미지가 아닐 때, 해당 형식으로 쓸 수 없을 때, 입출력 오류 시
     */
    public static S2File convertImage(Path sourceFile, Integer maxWidth, Integer maxHeight, boolean isFixedRate,
            Long maxSize, String maxSizeOverExtension, String newFileExtension, String newFilePath, String newFileName,
            boolean isSourceFileDelete) {
        requireFile(sourceFile);
        var sourceExtension = S2FileUtil.getExtension(sourceFile, true);
        var resultPath = targetPath(sourceFile, newFilePath, newFileName);
        try {
            var image = readUpright(Files.readAllBytes(sourceFile), maxWidth, maxHeight, isFixedRate);
            // 형식을 지정했으면 원본 형식으로는 저장해 보지 않는다 (ImageIO 가 쓰지 못하는 형식도 바꿀 수 있게)
            var hasNewExtension = newFileExtension != null && !newFileExtension.isBlank();
            var resultExtension = hasNewExtension ? newFileExtension.toLowerCase(Locale.ROOT) : sourceExtension;
            var encoded = encode(image, resultExtension);
            if (!hasNewExtension && maxSize != null && maxSize < encoded.length && maxSizeOverExtension != null
                    && !maxSizeOverExtension.isBlank()) {
                resultExtension = maxSizeOverExtension.toLowerCase(Locale.ROOT);
                if (!resultExtension.equals(sourceExtension)) {
                    encoded = encode(image, resultExtension);
                }
            }
            if (!resultExtension.equals(sourceExtension)) {
                resultPath = withExtension(resultPath, resultExtension);
            }

            createParent(resultPath);
            Files.write(resultPath, encoded);
            deleteSourceIfMoved(sourceFile, resultPath, isSourceFileDelete);
            return new S2File(resultPath, resultExtension, S2FileUtil.getBaseName(sourceFile));
        } catch (IOException e) {
            throw new S2RuntimeException("Cannot convert the image: " + sourceFile, e);
        }
    }

    /**
     * 이미지 사이즈를 변경한다.
     *
     * @param sourceFile         기존 파일
     * @param maxWidth           최대 너비(null: 기존 파일 너비 유지)
     * @param maxHeight          최대 높이(null: 기존 파일 높이 유지)
     * @param isFixedRate        가로세로 비율고정 여부(true: 비율 유지, false: 너비·높이를 각각 제한)
     * @param newFilePath        변경할 파일 경로(null: 기존 파일 경로)
     * @param newFileName        변경할 확장자 포함 파일명(null: 기존 확장자 포함 파일명)
     * @param isSourceFileDelete 기존 파일 삭제 여부 (결과 파일이 원본과 다를 때 저장 후 바로 삭제)
     * @return 결과 정보
     * @throws S2RuntimeException 원본이 없거나 이미지가 아닐 때, 입출력 오류 시
     */
    public static S2File imageResize(Path sourceFile, Integer maxWidth, Integer maxHeight, boolean isFixedRate,
            String newFilePath, String newFileName, boolean isSourceFileDelete) {
        return convertImage(sourceFile, maxWidth, maxHeight, isFixedRate, null, null, null, newFilePath, newFileName,
                isSourceFileDelete);
    }

    /**
     * 이미지 사이즈를 변경한다.
     * <ul>
     * <li>비율 고정: 너비·높이 제한 안에 들어가도록 같은 비율로 줄인다.</li>
     * <li>비율 무시: 제한을 넘는 쪽만 제한값으로 줄인다 (예: 400×100, 최대 너비 200 → 200×100).</li>
     * <li>제한보다 작으면 키우지 않고 원본 이미지를 그대로 반환한다.</li>
     * </ul>
     *
     * @param imageInputStream 이미지 InputStream (닫지 않음)
     * @param maxWidth         최대 너비(null: 기존 너비 유지)
     * @param maxHeight        최대 높이(null: 기존 높이 유지)
     * @param isFixedRate      가로세로 비율고정 여부
     * @return 변경된 이미지
     * @throws S2RuntimeException 이미지가 아니거나 {@link #MAX_PIXELS}를 넘을 때, 입출력 오류 시
     */
    public static BufferedImage imageResize(InputStream imageInputStream, Integer maxWidth, Integer maxHeight,
            boolean isFixedRate) {
        Objects.requireNonNull(imageInputStream, "imageInputStream");
        try {
            var bytes = S2StreamUtil.streamToByteArray(imageInputStream, false);
            return readUpright(bytes, maxWidth, maxHeight, isFixedRate);
        } catch (IOException e) {
            throw new S2RuntimeException("Cannot resize the image", e);
        }
    }

    /**
     * 이미지 파일 포맷을 변경한다.
     *
     * @param sourceFile         기존 파일
     * @param newFileExtension   변경할 확장자(null: 기존 파일 확장자 유지)
     * @param newFilePath        변경할 파일 경로(null: 기존 파일 경로)
     * @param newFileName        변경할 확장자 포함 파일명(null: 기존 파일명 + 새 확장자)
     * @param isSourceFileDelete 기존 파일 삭제 여부 (결과 파일이 원본과 다를 때 저장 후 바로 삭제)
     * @return 결과 정보
     * @throws S2RuntimeException 원본이 없거나 이미지가 아닐 때, 해당 형식으로 쓸 수 없을 때, 입출력 오류 시
     */
    public static S2File convertImageExtension(Path sourceFile, String newFileExtension, String newFilePath,
            String newFileName, boolean isSourceFileDelete) {
        requireFile(sourceFile);
        var sourceExtension = S2FileUtil.getExtension(sourceFile, true);
        var resultExtension = newFileExtension != null && !newFileExtension.isBlank()
                ? newFileExtension.toLowerCase(Locale.ROOT)
                : sourceExtension;
        var fileName = newFileName != null && !newFileName.isBlank() ? newFileName
                : S2FileUtil.getBaseName(sourceFile) + (resultExtension.isBlank() ? "" : "." + resultExtension);
        var resultPath = targetPath(sourceFile, newFilePath, fileName);
        try {
            createParent(resultPath);
            if (resultExtension.equals(sourceExtension)) {
                if (!isSameFile(sourceFile, resultPath)) {
                    Files.copy(sourceFile, resultPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                Files.write(resultPath, encode(readImage(sourceFile), resultExtension));
            }
            deleteSourceIfMoved(sourceFile, resultPath, isSourceFileDelete);
            return new S2File(resultPath, resultExtension, S2FileUtil.getBaseName(sourceFile));
        } catch (IOException e) {
            throw new S2RuntimeException("Cannot change the image format: " + sourceFile, e);
        }
    }

    /**
     * 이미지(InputStream)를 Base64로 인코딩한다. 스트림은 닫지 않는다.
     *
     * @param inputStream InputStream
     * @return Base64 문자열
     * @throws S2RuntimeException 읽기 실패 시
     * @details
     *          <dl>
     *          <dd>img 태그에 사용하는 경우 src=`data:image/jpeg;base64,${base64Image 문자열}` 처럼 활용한다.</dd>
     *          </dl>
     */
    public static String encodeImageToBase64(InputStream inputStream) {
        return encodeImageToBase64(inputStream, false);
    }

    /**
     * 이미지(InputStream)를 Base64로 인코딩한다.
     *
     * @param inputStream       InputStream
     * @param shouldCloseStream inputStream 을 닫을지 여부
     * @return Base64 문자열
     * @throws NullPointerException inputStream 이 null 일 때
     * @throws S2RuntimeException   읽기 실패 또는 {@link S2StreamUtil#DEFAULT_MAX_BYTES} 초과 시
     */
    public static String encodeImageToBase64(InputStream inputStream, boolean shouldCloseStream) {
        return Base64.getEncoder().encodeToString(S2StreamUtil.streamToByteArray(inputStream, shouldCloseStream));
    }

    /** JPEG quality used when this class writes JPEG | 이 클래스가 JPEG 를 쓸 때의 품질 */
    public static final float JPEG_QUALITY = 0.9f;

    /**
     * Fits an image within {@code maxWidth} x {@code maxHeight} (keeping the ratio), upright per its EXIF orientation.
     * JPEG and PNG are shrunk line by line while being read, so a 50-megapixel photo never needs its full size in memory. Returns the
     * same array when nothing changes (already small enough and upright).
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 이미지를 비율을 지켜 {@code maxWidth} x {@code maxHeight} 안에 맞추고, EXIF 방향대로 바로 세운다. JPEG·PNG 는 읽으면서 한 줄씩 줄여
     * 5천만 화소 사진도 원래 크기만큼 메모리를 쓰지 않는다. 바꿀 것이 없으면(이미 작고 바로 서 있으면) 같은 배열을 돌려준다.
     * <ul>
     * <li>형식: JPEG 는 JPEG(품질 {@link #JPEG_QUALITY}), 그 외는 PNG(투명도 유지, 무손실)로 쓴다.</li>
     * <li>크기 비교는 바로 세운 뒤 기준이다 (세로 사진은 가로·세로가 바뀜).</li>
     * </ul>
     *
     * @param image     이미지 바이트
     * @param maxWidth  최대 너비 (픽셀)
     * @param maxHeight 최대 높이 (픽셀)
     * @return 맞춘 이미지 바이트, 바꿀 것이 없으면 {@code image} 그대로
     * @throws S2RuntimeException 이미지가 아니거나 {@link #MAX_PIXELS}를 넘을 때
     */
    public static byte[] resizeToFit(byte[] image, int maxWidth, int maxHeight) {
        return fit(image, maxWidth, maxHeight, FitMode.RESIZE, Long.MAX_VALUE).bytes();
    }

    /**
     * Same as {@link #resizeToFit(byte[], int, int)}, but always re-encodes the image, so metadata such as EXIF
     * (camera, GPS location, time) is never kept — even when the image is already small and upright. Use it for
     * images that users upload and others will see.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * {@link #resizeToFit(byte[], int, int)} 와 같지만 언제나 다시 저장(재인코딩)하므로, 이미 작고 바로 서 있는 이미지도 EXIF(카메라·GPS 위치·시각) 같은
     * 메타데이터가 남지 않는다. 사용자가 올리고 다른 사람이 보는 이미지에 쓴다.
     * <ul>
     * <li>형식: JPEG 는 JPEG(품질 {@link #JPEG_QUALITY}), 그 외는 PNG(투명도 유지). 움직이는 GIF 는 첫 장면만 남는다.</li>
     * </ul>
     *
     * @param image     Image bytes | 이미지 바이트
     * @param maxWidth  Maximum width in pixels | 최대 너비 (픽셀)
     * @param maxHeight Maximum height in pixels | 최대 높이 (픽셀)
     * @return Re-encoded image bytes (a new array) | 다시 저장한 이미지 바이트 (새 배열)
     * @throws S2RuntimeException If not an image or larger than {@link #MAX_PIXELS} | 이미지가 아니거나 {@link #MAX_PIXELS}를 넘을 때
     */
    public static byte[] reencodeToFit(byte[] image, int maxWidth, int maxHeight) {
        return fit(image, maxWidth, maxHeight, FitMode.REENCODE, Long.MAX_VALUE).bytes();
    }

    /**
     * Like {@link #reencodeToFit(byte[], int, int)} — fits the size, turns upright and never keeps metadata — but avoids a
     * second lossy encode: a JPEG or PNG that is already small enough and upright is checked by decoding it fully, then only
     * its metadata is removed without touching the image data (lossless). Use it for uploads that were already shrunk in the
     * browser ({@code s2.image.js}). When it has to be encoded again, a picture without any transparent pixel becomes JPEG, even if the
     * file has an alpha channel; otherwise PNG.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * {@link #reencodeToFit(byte[], int, int)} 처럼 크기를 맞추고 바로 세우며 메타데이터를 남기지 않지만, 두 번 손실 압축하지 않는다.
     * 이미 작고 바로 서 있는 JPEG·PNG 는 끝까지 풀어 보아 이미지인지 확인한 뒤, 그림 데이터는 그대로 두고 메타데이터만 떼어 낸다(무손실).
     * 브라우저에서 이미 줄여 올린 사진({@code s2.image.js})에 쓴다.
     * <ul>
     * <li>떼어 내는 것: JPEG 의 EXIF·XMP(APP1)·그 밖의 APPn·주석, PNG 의 글 조각(tEXt·zTXt·iTXt)·eXIf·tIME 등 표시에 필요 없는 조각,
     * 그리고 끝 표시 뒤에 붙은 데이터. 남기는 것: 그림 데이터와 색 정보(JFIF·ICC 프로필·Adobe 색 방식 표시, PNG 의 gAMA·cHRM·sRGB·iCCP·tRNS 등).</li>
     * <li>다시 저장해야 할 때(크기를 넘음·회전 정보가 있음·JPEG/PNG 가 아님): 투명한 부분이 없으면 JPEG(품질 {@link #JPEG_QUALITY}),
     * 있으면 PNG. 투명 채널이 있어도 비치는 픽셀이 없으면 JPEG 로 저장한다. 움직이는 GIF 는 첫 장면만 남는다.</li>
     * </ul>
     *
     * @param image     Image bytes | 이미지 바이트
     * @param maxWidth  Maximum width in pixels | 최대 너비 (픽셀)
     * @param maxHeight Maximum height in pixels | 최대 높이 (픽셀)
     * @return JPEG or PNG bytes without metadata (a new array) | 메타데이터가 없는 JPEG 또는 PNG 바이트 (새 배열)
     * @throws S2RuntimeException If not an image or larger than {@link #MAX_PIXELS} | 이미지가 아니거나 {@link #MAX_PIXELS}를 넘을 때
     */
    public static byte[] sanitizeToFit(byte[] image, int maxWidth, int maxHeight) {
        return fit(image, maxWidth, maxHeight, FitMode.SANITIZE, Long.MAX_VALUE).bytes();
    }

    /**
     * Same as {@link #sanitizeToFit(byte[], int, int)}, but a JPEG or PNG larger than {@code losslessMaxBytes} is re-encoded
     * even when it already fits (an oversized file served to every viewer). If re-encoding does not make it smaller, the
     * metadata-stripped original is kept, so a file is never compressed again for nothing.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * {@link #sanitizeToFit(byte[], int, int)} 와 같지만, 크기 안이라도 {@code losslessMaxBytes} 를 넘는 JPEG·PNG 는 다시 저장한다
     * (보는 사람마다 내려받는 지나치게 큰 파일). 다시 저장해도 작아지지 않으면 메타데이터만 뗀 원본을 쓴다 — 쓸모없이 다시 압축하지 않는다.
     *
     * @param image            Image bytes | 이미지 바이트
     * @param maxWidth         Maximum width in pixels | 최대 너비 (픽셀)
     * @param maxHeight        Maximum height in pixels | 최대 높이 (픽셀)
     * @param losslessMaxBytes Largest file kept without re-encoding | 다시 저장하지 않고 둘 최대 파일 크기 (바이트)
     * @return JPEG or PNG bytes without metadata | 메타데이터가 없는 JPEG 또는 PNG 바이트
     * @throws S2RuntimeException If not an image or larger than {@link #MAX_PIXELS} | 이미지가 아니거나 {@link #MAX_PIXELS}를 넘을 때
     */
    public static byte[] sanitizeToFit(byte[] image, int maxWidth, int maxHeight, long losslessMaxBytes) {
        if (losslessMaxBytes < 1) {
            throw new IllegalArgumentException("losslessMaxBytes must be at least 1: " + losslessMaxBytes);
        }
        return fit(image, maxWidth, maxHeight, FitMode.SANITIZE, losslessMaxBytes).bytes();
    }

    /**
     * Makes several sizes of an uploaded photo while decoding it only once. The largest size is exactly what
     * {@link #sanitizeToFit(byte[], int, int, long)} returns; the smaller ones are made from the same decoded picture and use the same
     * format. Faster than sanitizing first and then calling {@link #resizeToFit(byte[], int, int)} per thumbnail, and sharper, because no
     * size is made from an already recompressed photo.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 올린 사진을 한 번만 풀어 여러 크기로 만든다. 가장 큰 크기는 {@link #sanitizeToFit(byte[], int, int, long)} 의 결과 그대로이고, 더 작은
     * 크기는 이미 푼 그림에서 같은 형식으로 만든다. 정리한 뒤 썸네일마다 {@link #resizeToFit(byte[], int, int)} 를 부르는 것보다 빠르고, 다시 압축한
     * 사진을 또 줄이지 않아 더 선명하다.
     *
     * <pre>{@code
     * Map<Integer, byte[]> sizes = S2ImageUtil.sanitizeToFit(upload, List.of(2048, 1440, 640), 2 * 1024 * 1024);
     * }</pre>
     *
     * @param image            Image bytes | 이미지 바이트
     * @param maxSides         Longest sides in pixels, in any order | 긴 변의 최대 길이 (픽셀, 순서는 상관없음)
     * @param losslessMaxBytes Largest file kept without re-encoding | 다시 저장하지 않고 둘 최대 파일 크기 (바이트)
     * @return Longest side → image, largest first; a photo that is already smaller than a side has the same array there as for the next
     *         larger side | 긴 변 → 사진 (큰 것부터). 사진이 이미 그 크기보다 작으면 바로 위 크기와 같은 배열
     * @throws S2RuntimeException If not an image or larger than {@link #MAX_PIXELS} | 이미지가 아니거나 {@link #MAX_PIXELS}를 넘을 때
     */
    public static Map<Integer, byte[]> sanitizeToFit(byte[] image, Collection<Integer> maxSides, long losslessMaxBytes) {
        var sides = new TreeSet<Integer>(Comparator.reverseOrder());
        sides.addAll(maxSides);
        if (sides.isEmpty() || sides.last() < 1 || losslessMaxBytes < 1) {
            throw new IllegalArgumentException("maxSides and losslessMaxBytes must be at least 1: " + maxSides + ", " + losslessMaxBytes);
        }
        var largest = fit(image, sides.first(), sides.first(), FitMode.SANITIZE, losslessMaxBytes);
        var bytes = largest.bytes();
        var format = bytes[0] == (byte) 0xFF ? "jpg" : "png"; // SANITIZE 의 결과는 JPEG 아니면 PNG
        var sizes = new LinkedHashMap<Integer, byte[]>();
        try {
            for (var side : sides) {
                var smaller = scaleToFit(largest.picture(), side, side);
                if (smaller != largest.picture()) {
                    bytes = encode(smaller, format);
                }
                sizes.put(side, bytes);
            }
        } catch (IOException e) {
            throw new S2RuntimeException("Cannot fit the image size: " + e.getMessage(), e);
        }
        return sizes;
    }

    /**
     * Removes only the metadata of a JPEG or PNG, without decoding the picture — a fraction of a millisecond for a photo the browser
     * already shrunk. For a file that {@link #sanitizeToFit(byte[], int, int)} would not re-encode, the result is the same bytes. Use it
     * to store an upload right away and make the thumbnails later.
     * <p>
     * The picture itself is not checked, so a file with damaged image data passes, and the size is not limited: check the file size and the
     * dimensions first.
     * </p>
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * JPEG·PNG 의 메타데이터만 뗀다. 그림을 풀지 않으므로 브라우저에서 이미 줄인 사진이면 1밀리초도 걸리지 않는다.
     * {@link #sanitizeToFit(byte[], int, int)} 가 다시 저장하지 않을 사진이면 결과 바이트가 서로 같다. 올린 사진을 바로 저장하고 썸네일은 나중에
     * 만들 때 쓴다.
     * <p>
     * 그림은 확인하지 않는다 — 그림 데이터가 깨진 파일도 통과하고 크기 제한도 없으므로, 파일 크기와 가로·세로는 먼저 확인한다.
     * </p>
     *
     * <pre>{@code
     * byte[] clean = S2ImageUtil.stripMetadata(upload);
     * if (clean == null) {
     *     clean = S2ImageUtil.sanitizeToFit(upload, 2048, 2048);
     * }
     * }</pre>
     *
     * @param image Image bytes | 이미지 바이트
     * @return The image without metadata (a new array), or {@code null} when that is not enough: not a JPEG or PNG, a photo that its EXIF
     *         orientation turns, or a file with an unexpected structure | 메타데이터를 뗀 이미지 (새 배열). 떼는 것만으로 안 되면
     *         {@code null} — JPEG·PNG 가 아니거나, EXIF 회전 정보대로 돌려야 하는 사진이거나, 파일 구조가 예상과 다를 때
     */
    public static byte[] stripMetadata(byte[] image) {
        Objects.requireNonNull(image, "image");
        if (exifOrientation(image) > 1) {
            return null; // 회전 정보를 떼면 옆으로 누운 채 보인다
        }
        var jpeg = stripJpegMetadata(image);
        return jpeg != null ? jpeg : stripPngMetadata(image);
    }

    /* RESIZE: 바꿀 것이 없으면 원본, REENCODE: 늘 다시 저장(형식 유지), SANITIZE: 무손실로 메타데이터만 떼거나 다시 저장(불투명하면 JPEG) */
    private enum FitMode {
        RESIZE, REENCODE, SANITIZE
    }

    /** 맞춘 사진과 그것을 푼 그림 (바꿀 것이 없어 풀지 않았으면 {@code null}) */
    private record Fitted(byte[] bytes, BufferedImage picture) {
    }

    private static Fitted fit(byte[] image, int maxWidth, int maxHeight, FitMode mode, long losslessMaxBytes) {
        Objects.requireNonNull(image, "image");
        if (maxWidth < 1 || maxHeight < 1) {
            throw new IllegalArgumentException("The maximum size must be at least 1: " + maxWidth + "x" + maxHeight);
        }
        var orientation = exifOrientation(image);
        var quarter = orientation >= 5;
        try {
            return withReader(image, reader -> {
                BufferedImage decoded = null;
                /* 바이트 기준을 넘어 다시 저장할 때, 결과가 더 크면 대신 쓸 무손실 결과 */
                byte[] losslessFallback = null;
                var format = reader.getFormatName().toLowerCase(Locale.ROOT);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                // Limits in stored orientation | 저장된 방향 기준 한도
                var target = targetSize(width, height, quarter ? maxHeight : maxWidth, quarter ? maxWidth : maxHeight, true);
                if (target[0] == width && target[1] == height && orientation <= 1) {
                    if (mode == FitMode.RESIZE) {
                        return new Fitted(image, null);
                    }
                    if (mode == FitMode.SANITIZE && (format.equals("jpeg") || format.equals("png"))) {
                        // 그림 데이터가 끝까지 풀리는지 확인한 뒤 메타데이터만 뗀다 — 다시 압축하지 않는다
                        var full = reader.read(0);
                        var stripped = format.equals("png") ? stripPngMetadata(image) : stripJpegMetadata(image);
                        if (stripped != null && (stripped.length <= losslessMaxBytes || format.equals("jpeg") && isCompactJpeg(image, 1))) {
                            return new Fitted(stripped, full);
                        }
                        losslessFallback = stripped;
                        // 구조를 못 따라가면 이미 푼 그림을 다시 저장한다(입력은 앞으로만 읽으므로 다시 읽지 않음)
                        decoded = full;
                    }
                }
                if (decoded == null) {
                    decoded = readScaled(reader, image, target);
                }
                decoded = applyOrientation(decoded, orientation);
                var jpeg = mode == FitMode.SANITIZE ? isOpaque(decoded) : format.equals("jpeg") || format.equals("jpg");
                var encoded = encode(decoded, jpeg ? "jpg" : "png");
                return new Fitted(losslessFallback != null && losslessFallback.length <= encoded.length ? losslessFallback : encoded, decoded);
            });
        } catch (IOException e) {
            throw new S2RuntimeException("Cannot fit the image size: " + e.getMessage(), e);
        }
    }

    /** 비치는 픽셀이 하나도 없는지. 투명 채널이 있어도 모두 불투명한 그림이 많다(화면 캡처, 편집기에서 저장한 사진) */
    private static boolean isOpaque(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) {
            return true;
        }
        int width = image.getWidth();
        var line = new int[width];
        for (int y = 0; y < image.getHeight(); y++) {
            for (int color : image.getRGB(0, y, width, 1, line, 0, width)) {
                if (color >>> 24 != 255) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Scales a decoded image to fit within the size, keeping the ratio (never enlarges) | 디코딩한 이미지를 비율을 지켜 크기 안에
     * 맞춤 (키우지 않음)
     *
     * @param image     이미지
     * @param maxWidth  최대 너비
     * @param maxHeight 최대 높이
     * @return 맞춘 이미지 (이미 작으면 같은 이미지)
     */
    public static BufferedImage scaleToFit(BufferedImage image, int maxWidth, int maxHeight) {
        return resize(Objects.requireNonNull(image, "image"), maxWidth, maxHeight, true);
    }

    /**
     * The EXIF orientation of a JPEG (1 = upright, 6 = turn 90 degrees clockwise, 3 = 180, 8 = 90 counter-clockwise,
     * 2/4/5/7 mirrored); 1 when absent or not a JPEG. Phones store portrait photos sideways with this tag.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * JPEG 의 EXIF 방향 (1 = 바로, 6 = 시계 방향 90도, 3 = 180도, 8 = 반시계 90도, 2/4/5/7 = 좌우 반전 포함). 없거나 JPEG 가 아니면 1. 휴대폰은 세로
     * 사진을 옆으로 눕혀 저장하고 이 값을 붙인다.
     *
     * @param image 이미지 바이트
     * @return 1 ~ 8
     */
    public static int exifOrientation(byte[] image) {
        if (image == null || image.length < 4 || (image[0] & 0xFF) != 0xFF || (image[1] & 0xFF) != 0xD8) {
            return 1;
        }
        var pos = 2;
        while (pos + 4 <= image.length && (image[pos] & 0xFF) == 0xFF) {
            var marker = image[pos + 1] & 0xFF;
            var length = ((image[pos + 2] & 0xFF) << 8) | (image[pos + 3] & 0xFF);
            if (marker == 0xDA || marker == 0xD9 || length < 2) {
                break; // Image data starts; no more metadata | 이미지 데이터 시작
            }
            var start = pos + 4;
            if (marker == 0xE1 && start + 14 <= image.length && image[start] == 'E' && image[start + 1] == 'x'
                    && image[start + 2] == 'i' && image[start + 3] == 'f') {
                var orientation = tiffOrientation(image, start + 6, Math.min(image.length, pos + 2 + length));
                if (orientation > 0) {
                    return orientation;
                }
            }
            pos += 2 + length;
        }
        return 1;
    }

    private static int tiffOrientation(byte[] b, int tiff, int end) {
        if (tiff + 8 > end) {
            return 0;
        }
        var little = b[tiff] == 'I' && b[tiff + 1] == 'I';
        if (!little && !(b[tiff] == 'M' && b[tiff + 1] == 'M')) {
            return 0;
        }
        var ifd = tiff + (int) readInt(b, tiff + 4, 4, little);
        if (ifd < tiff || ifd + 2 > end) {
            return 0;
        }
        var count = (int) readInt(b, ifd, 2, little);
        for (int i = 0; i < count; i++) {
            var entry = ifd + 2 + i * 12;
            if (entry + 12 > end) {
                return 0;
            }
            if (readInt(b, entry, 2, little) == 0x0112) {
                var value = (int) readInt(b, entry + 8, 2, little);
                return value >= 1 && value <= 8 ? value : 0;
            }
        }
        return 0;
    }

    static long readInt(byte[] b, int at, int size, boolean little) {
        long value = 0;
        for (int i = 0; i < size; i++) {
            var octet = b[at + (little ? size - 1 - i : i)] & 0xFF;
            value = (value << 8) | octet;
        }
        return value;
    }

    /**
     * Turns an image upright for its EXIF orientation | EXIF 방향대로 이미지를 바로 세움
     *
     * @param image       이미지
     * @param orientation EXIF 방향 (1 ~ 8)
     * @return 바로 세운 이미지 (1 이면 같은 이미지)
     */
    public static BufferedImage applyOrientation(BufferedImage image, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return image;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        var quarter = orientation >= 5;
        var transform = new AffineTransform();
        switch (orientation) {
        case 2 -> transform.setTransform(-1, 0, 0, 1, w, 0);
        case 3 -> transform.setTransform(-1, 0, 0, -1, w, h);
        case 4 -> transform.setTransform(1, 0, 0, -1, 0, h);
        case 5 -> transform.setTransform(0, 1, 1, 0, 0, 0);
        case 6 -> transform.setTransform(0, 1, -1, 0, h, 0);
        case 7 -> transform.setTransform(0, -1, -1, 0, h, w);
        case 8 -> transform.setTransform(0, -1, 1, 0, 0, w);
        default -> {
            return image;
        }
        }
        var type = image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        var output = new BufferedImage(quarter ? h : w, quarter ? w : h, type);
        var graphics = output.createGraphics();
        try {
            graphics.drawImage(image, transform, null);
        } finally {
            graphics.dispose();
        }
        return output;
    }

    // ------------------------------------------------------------------------

    private static void requireFile(Path sourceFile) {
        Objects.requireNonNull(sourceFile, "sourceFile");
        if (!Files.isRegularFile(sourceFile)) {
            throw new S2RuntimeException("Image file not found: " + sourceFile);
        }
    }

    private static Path targetPath(Path sourceFile, String newFilePath, String newFileName) {
        var directory = newFilePath != null && !newFilePath.isBlank() ? Paths.get(newFilePath)
                : sourceFile.toAbsolutePath().getParent();
        var name = newFileName != null && !newFileName.isBlank() ? newFileName : sourceFile.getFileName().toString();
        return directory.resolve(name);
    }

    private static Path withExtension(Path path, String extension) {
        var name = path.getFileName().toString();
        var dot = name.lastIndexOf('.');
        return path.resolveSibling((dot > 0 ? name.substring(0, dot) : name) + "." + extension);
    }

    private static void createParent(Path path) throws IOException {
        var parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    private static boolean isSameFile(Path a, Path b) throws IOException {
        return Files.exists(b) && Files.isSameFile(a, b);
    }

    /** Deletes right after the result is written; all streams on the source are closed by then | 결과를 쓴 직후 삭제 (원본 스트림은 이미 닫힘) */
    private static void deleteSourceIfMoved(Path sourceFile, Path resultPath, boolean isSourceFileDelete)
            throws IOException {
        if (isSourceFileDelete && !isSameFile(sourceFile, resultPath)) {
            Files.deleteIfExists(sourceFile);
        }
    }

    /** Reads and turns upright per EXIF, since re-encoding drops the tag | 읽고 EXIF 대로 바로 세움 (다시 쓰면 태그가 사라지므로) */
    private static BufferedImage readImage(Path file) throws IOException {
        var bytes = Files.readAllBytes(file);
        return readUpright(bytes);
    }

    /** Reads an image turned upright per its EXIF orientation | EXIF 방향대로 바로 세워 읽음 */
    static BufferedImage readUpright(byte[] bytes) throws IOException {
        return readUpright(bytes, null, null, true);
    }

    /** 바로 세우고 크기 제한 안에 맞춰 읽는다 */
    private static BufferedImage readUpright(byte[] bytes, Integer maxWidth, Integer maxHeight, boolean isFixedRate)
            throws IOException {
        var orientation = exifOrientation(bytes);
        var quarter = orientation >= 5; // 옆으로 누워 저장된 사진은 제한도 바꿔 적용한다
        var image = withReader(bytes, reader -> readScaled(reader, bytes, targetSize(reader.getWidth(0), reader.getHeight(0),
                quarter ? maxHeight : maxWidth, quarter ? maxWidth : maxHeight, isFixedRate)));
        return applyOrientation(grayAlphaToRgb(image), orientation);
    }

    /** 투명도가 있는 회색 그림은 그리거나 JPEG 로 저장할 때 밝아지므로 RGB 로 바꾼다. 그 밖의 그림은 그대로 */
    private static BufferedImage grayAlphaToRgb(BufferedImage image) {
        var gray = image.getType() == BufferedImage.TYPE_CUSTOM && image.getColorModel().getColorSpace().getType() == ColorSpace.TYPE_GRAY;
        return gray ? S2ImageShrinker.toRgb(image) : image;
    }

    @FunctionalInterface
    private interface ReaderTask<T> {
        T run(ImageReader reader) throws IOException;
    }

    /** Reads the declared size first and refuses huge images before decoding | 선언된 크기를 먼저 읽어 거대한 이미지는 디코딩 전에 거부 */
    private static <T> T withReader(byte[] image, ReaderTask<T> task) throws IOException {
        try (var imageInput = new BytesInput(image)) {
            S2ImageGuard.check(image);
            var readers = ImageIO.getImageReaders(imageInput);
            if (!readers.hasNext()) {
                throw new S2LocalizedIOException("Cannot read the image (unsupported format or damaged file, " + image.length
                        + " bytes; supported: " + String.join(", ", ImageIO.getReaderFormatNames()) + ")",
                        S2KitMessages.key("s2kit.image.unreadable"));
            }
            var reader = readers.next();
            try {
                reader.setInput(imageInput, true, true);
                var pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_PIXELS) {
                    throw new S2LocalizedIOException("Image resolution is too large: " + reader.getWidth(0) + "x" + reader.getHeight(0) + " ("
                            + pixels + " pixels, limit " + MAX_PIXELS + ")",
                            S2KitMessages.key("s2kit.image.tooLarge"));
                }
                return task.run(reader);
            } finally {
                reader.dispose();
            }
        } catch (RuntimeException e) {
            throw damaged(e);
        }
    }

    /** 깨진 파일이면 ImageIO 가 IOException 대신 배열 범위 같은 예외를 그대로 던지기도 한다 */
    static IOException damaged(RuntimeException e) {
        if (e instanceof S2RuntimeException) {
            throw e;
        }
        return new S2LocalizedIOException("Cannot read the image (damaged file): " + e, e, S2KitMessages.key("s2kit.image.unreadable"));
    }

    /** 메모리의 파일 내용을 그대로 읽는다. {@link ImageIO#createImageInputStream}은 되감기용으로 임시 파일이나 메모리에 한 번 더 복사한다 */
    static final class BytesInput extends ImageInputStreamImpl {
        private final byte[] data;

        BytesInput(byte[] data) {
            this.data = data;
        }

        @Override
        public int read() throws IOException {
            checkClosed();
            bitOffset = 0;
            return streamPos < data.length ? data[(int) streamPos++] & 0xFF : -1;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            checkClosed();
            Objects.checkFromIndexSize(offset, length, target.length);
            bitOffset = 0;
            if (length == 0) {
                return 0;
            }
            if (streamPos >= data.length) {
                return -1;
            }
            int count = (int) Math.min(length, data.length - streamPos);
            System.arraycopy(data, (int) streamPos, target, offset, count);
            streamPos += count;
            return count;
        }

        @Override
        public long length() {
            return data.length;
        }
    }

    /** 목표 크기(원본 이하)로 읽는다. 큰 사진도 원본 크기만큼 메모리를 쓰지 않는다 */
    private static BufferedImage readScaled(ImageReader reader, byte[] image, int[] target) throws IOException {
        if (target[0] == reader.getWidth(0) && target[1] == reader.getHeight(0)) {
            return reader.read(0);
        }
        var shrunk = S2ImageShrinker.read(reader, image, target[0], target[1]);
        if (shrunk != null) {
            return shrunk;
        }
        // 한 줄씩 받을 수 없는 그림(GIF·BMP·인터레이스 PNG 등)은 풀어 놓고 줄인다
        return withReader(image, again -> {
            int width = again.getWidth(0);
            int height = again.getHeight(0);
            // 건너뛰어 읽으면 글자·가는 선이 깨지므로 메모리를 너무 많이 쓸 때만, 목표보다 작아지지 않는 범위에서 건너뛴다
            int stepX = 1;
            int stepY = 1;
            while ((long) (width / stepX) * (height / stepY) > MAX_DETAIL_PIXELS) {
                int spareX = width / stepX / target[0];
                int spareY = height / stepY / target[1];
                if (Math.max(spareX, spareY) < 2) {
                    break;
                }
                if (spareX >= spareY) {
                    stepX *= 2;
                } else {
                    stepY *= 2;
                }
            }
            var param = again.getDefaultReadParam();
            param.setSourceSubsampling(stepX, stepY, 0, 0);
            return resize(again.read(0, param), target[0], target[1], false);
        });
    }

    /** 제한 안에 들어가는 너비·높이 (키우지 않음) */
    private static int[] targetSize(int width, int height, Integer maxWidth, Integer maxHeight, boolean isFixedRate) {
        int newWidth = width;
        int newHeight = height;
        if (isFixedRate) {
            double scale = 1.0;
            if (maxWidth != null && width > maxWidth) {
                scale = Math.min(scale, (double) maxWidth / width);
            }
            if (maxHeight != null && height > maxHeight) {
                scale = Math.min(scale, (double) maxHeight / height);
            }
            newWidth = Math.max(1, (int) Math.round(width * scale));
            newHeight = Math.max(1, (int) Math.round(height * scale));
        } else {
            if (maxWidth != null && width > maxWidth) {
                newWidth = Math.max(1, maxWidth);
            }
            if (maxHeight != null && height > maxHeight) {
                newHeight = Math.max(1, maxHeight);
            }
        }
        return new int[] { newWidth, newHeight };
    }

    private static BufferedImage resize(BufferedImage image, Integer maxWidth, Integer maxHeight, boolean isFixedRate) {
        int width = image.getWidth();
        int height = image.getHeight();
        var target = targetSize(width, height, maxWidth, maxHeight, isFixedRate);
        int newWidth = target[0];
        int newHeight = target[1];
        if (newWidth == width && newHeight == height) {
            return image;
        }
        if (S2ImageShrinker.isSuitable(width, height)) {
            return S2ImageShrinker.shrink(image, newWidth, newHeight);
        }
        // TYPE_CUSTOM (e.g. some PNGs) cannot be constructed, so use a standard type | TYPE_CUSTOM 은 생성할 수 없으므로 표준 타입 사용
        var type = image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        var output = new BufferedImage(newWidth, newHeight, type);
        var graphics = output.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(image, 0, 0, newWidth, newHeight, null);
        } finally {
            graphics.dispose();
        }
        return output;
    }

    /**
     * JPEG without metadata segments: keeps SOI, JFIF (APP0), ICC profile (APP2), Adobe colour transform (APP14), tables, frames and scans up to
     * EOI; drops EXIF/XMP (APP1), other APPn, comments and anything after EOI. {@code null} when the structure is not as expected.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 메타데이터 조각을 뺀 JPEG — SOI·JFIF(APP0)·ICC 프로필(APP2)·Adobe 색 방식 표시(APP14)·표·프레임·스캔을 EOI 까지 남기고, EXIF·XMP(APP1)·그 밖의
     * APPn·주석·EOI 뒤 데이터를 뺀다. 구조가 예상과 다르면 {@code null}(호출한 쪽이 다시 저장).
     */
    static byte[] stripJpegMetadata(byte[] jpeg) {
        if (jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            return null;
        }
        var out = new ByteArrayOutputStream(jpeg.length);
        out.write(0xFF);
        out.write(0xD8);
        boolean marked = false; // 색 방식을 알려 주는 JFIF·Adobe 조각을 남겼는지
        boolean guessed = false; // 그런 조각이 없으면 Java 가 색 방식을 짐작해야 하는 프레임인지
        boolean exif = false;
        int pos = 2;
        while (pos + 2 <= jpeg.length) {
            if ((jpeg[pos] & 0xFF) != 0xFF) {
                return null;
            }
            int marker = jpeg[pos + 1] & 0xFF;
            if (marker == 0xFF) { // 채움 바이트
                pos++;
                continue;
            }
            if (marker == 0xD9) { // EOI — 뒤에 붙은 데이터는 버린다
                out.write(0xFF);
                out.write(0xD9);
                return exif && guessed && !marked ? withJfif(out.toByteArray()) : out.toByteArray();
            }
            if (pos + 4 > jpeg.length) {
                return null;
            }
            int length = ((jpeg[pos + 2] & 0xFF) << 8) | (jpeg[pos + 3] & 0xFF);
            int end = pos + 2 + length;
            if (length < 2 || end > jpeg.length) {
                return null;
            }
            boolean drop = marker == 0xFE || (marker >= 0xE1 && marker <= 0xEF && marker != 0xE2);
            if (marker == 0xE2 && !startsWith(jpeg, pos + 4, end, "ICC_PROFILE\0")) {
                drop = true; // APP2 중 색 정보(ICC)만 남긴다
            }
            if (!drop) {
                out.write(jpeg, pos, end - pos);
            }
            if (marker == 0xEE && end - pos >= 16 && startsWith(jpeg, pos + 4, end, "Adobe")) {
                // 색을 담은 방식(RGB·YCbCr·CMYK)이 적혀 있어 빼면 색이 바뀐다 — 그것이 적힌 앞 12바이트만 남긴다
                out.writeBytes(new byte[] { (byte) 0xFF, (byte) 0xEE, 0, 14 });
                out.write(jpeg, pos + 4, 12);
                marked = true;
            }
            marked |= marker == 0xE0 && startsWith(jpeg, pos + 4, end, "JFIF\0");
            exif |= marker == 0xE1 && startsWith(jpeg, pos + 4, end, "Exif\0");
            guessed |= marker >= 0xC0 && marker <= 0xC2 && end - pos >= 19 && isUnusualColorFrame(jpeg, pos + 4);
            pos = end;
            if (marker == 0xDA) { // SOS — 다음 표시(RST 제외)까지가 압축된 그림 데이터
                int scan = pos;
                while (scan + 1 < jpeg.length) {
                    if ((jpeg[scan] & 0xFF) == 0xFF) {
                        int next = jpeg[scan + 1] & 0xFF;
                        if (next != 0x00 && (next < 0xD0 || next > 0xD7)) {
                            break;
                        }
                    }
                    scan++;
                }
                if (scan + 1 >= jpeg.length) {
                    return null;
                }
                out.write(jpeg, pos, scan - pos);
                pos = scan;
            }
        }
        return null;
    }

    /** 세 성분의 이름이 1·2·3(YCbCr)도 R·G·B 도 아닌 프레임인지. 이런 사진은 JFIF·EXIF·Adobe 표시가 없으면 Java 가 RGB 로 잘못 읽을 수 있다 */
    private static boolean isUnusualColorFrame(byte[] jpeg, int frame) {
        int names = (jpeg[frame + 6] & 0xFF) << 16 | (jpeg[frame + 9] & 0xFF) << 8 | jpeg[frame + 12] & 0xFF;
        return jpeg[frame + 5] == 3 && names != 0x010203 && names != ('R' << 16 | 'G' << 8 | 'B');
    }

    /** SOI 바로 뒤에 JFIF 조각을 넣은 JPEG — 색 방식이 YCbCr 임을 알려 주던 EXIF 를 뺀 자리를 대신한다 */
    private static byte[] withJfif(byte[] jpeg) {
        var out = new ByteArrayOutputStream(jpeg.length + 18);
        out.write(jpeg, 0, 2);
        out.writeBytes(new byte[] { (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0 });
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /** 품질 {@link #JPEG_QUALITY}로 저장한 JPEG 의 밝기 양자화 값 가운데 낮은 주파수 28칸의 합 */
    private static final int OWN_QUANTIZATION = 136;

    /**
     * JPEG 을 줄여 품질 {@link #JPEG_QUALITY}로 다시 저장해도 작아지지 않을지, 풀지 않고 머리글만 보고 판단한다. 원본이 이미 거칠게(낮은 품질로)
     * 저장돼 있으면 조금 줄여서는 오히려 커진다. 거친 정도는 파일 크기를 좌우하는 낮은 주파수의 양자화 값으로 안다. 기준(1.25배·세제곱·1.5배)은
     * 문서·화면·사진을 여러 품질과 비율로 저장해 보고 정했다.
     *
     * @param jpeg  JPEG 바이트
     * @param ratio 원본 길이 ÷ 줄인 길이 (1 이면 크기 그대로)
     * @return 작아지지 않거나 거의 그대로일 것이면 true, 작아질 것이거나 알 수 없으면 false
     */
    static boolean isCompactJpeg(byte[] jpeg, double ratio) {
        var found = new int[3]; // 양자화 값의 합, 성분 수, 밝기 성분의 표본 비율
        eachJpegSegment(jpeg, (marker, start, end) -> {
            if (marker == 0xDB) { // 양자화 표(여러 개일 수 있음)
                int size;
                for (int table = start; table < end; table += 1 + 64 * size) {
                    size = (jpeg[table] & 0xF0) == 0 ? 1 : 2;
                    if ((jpeg[table] & 0x0F) == 0 && table + 64 * size < end) { // 0번이 밝기
                        found[0] = 0;
                        for (int i = table + 1; i <= table + 28 * size; i++) {
                            found[0] += (jpeg[i] & 0xFF) << (size == 2 && (i - table) % 2 == 1 ? 8 : 0);
                        }
                    }
                }
            } else if (marker >= 0xC0 && marker <= 0xC2 && start + 8 <= end) {
                found[1] = jpeg[start + 5];
                found[2] = jpeg[start + 7];
            }
        });
        // 색을 줄이지 않고 저장한 사진은 다시 저장할 때 색 정보가 줄어 그만큼 더 작아진다
        var needed = OWN_QUANTIZATION * 1.25 * ratio * ratio * ratio * (found[1] == 3 && found[2] != 0x22 ? 1.5 : 1);
        return (found[1] == 1 || found[1] == 3) && found[0] >= needed;
    }

    /** JPEG 조각의 종류와 내용의 범위 */
    @FunctionalInterface
    interface JpegSegment {
        void visit(int marker, int start, int end);
    }

    /** 그림 데이터 앞에 있는 JPEG 조각을 차례로 넘긴다. 구조가 예상과 다르면 거기서 그친다 */
    static void eachJpegSegment(byte[] jpeg, JpegSegment segment) {
        int at = 2;
        while (at + 4 < jpeg.length && (jpeg[at] & 0xFF) == 0xFF && (jpeg[at + 1] & 0xFF) != 0xDA) {
            int marker = jpeg[at + 1] & 0xFF;
            if (marker == 0xFF) {
                at++; // 채움 바이트
                continue;
            }
            int end = at + 2 + ((jpeg[at + 2] & 0xFF) << 8 | jpeg[at + 3] & 0xFF);
            if (end <= at + 4 || end > jpeg.length) {
                return;
            }
            segment.visit(marker, at + 4, end);
            at = end;
        }
    }

    /**
     * PNG with only the chunks needed to show it: IHDR, PLTE, IDAT, IEND and colour/transparency chunks (tRNS, gAMA, cHRM,
     * sRGB, iCCP, sBIT, pHYs). Text, eXIf, tIME and any other chunk are dropped, as is anything after IEND. {@code null} when
     * the structure is not as expected.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 표시에 필요한 조각만 남긴 PNG — IHDR·PLTE·IDAT·IEND 와 색·투명 조각(tRNS·gAMA·cHRM·sRGB·iCCP·sBIT·pHYs). 글 조각·eXIf·tIME 등
     * 나머지와 IEND 뒤 데이터는 뺀다. 구조가 예상과 다르면 {@code null}.
     */
    static byte[] stripPngMetadata(byte[] png) {
        if (png.length < 8 || (png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
            return null;
        }
        var out = new ByteArrayOutputStream(png.length);
        out.write(png, 0, 8);
        int pos = 8;
        while (pos + 12 <= png.length) {
            long length = ((png[pos] & 0xFFL) << 24) | ((png[pos + 1] & 0xFF) << 16) | ((png[pos + 2] & 0xFF) << 8) | (png[pos + 3] & 0xFF);
            long end = pos + 12 + length;
            if (end > png.length) {
                return null;
            }
            var type = new String(png, pos + 4, 4, StandardCharsets.US_ASCII);
            if (KEPT_PNG_CHUNKS.contains(type)) {
                out.write(png, pos, (int) (end - pos));
            }
            pos = (int) end;
            if (type.equals("IEND")) {
                return out.toByteArray();
            }
        }
        return null;
    }

    private static final Set<String> KEPT_PNG_CHUNKS = Set.of("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA",
            "cHRM", "sRGB", "iCCP", "sBIT", "pHYs");

    private static boolean startsWith(byte[] bytes, int from, int end, String ascii) {
        if (from + ascii.length() > end) {
            return false;
        }
        for (int i = 0; i < ascii.length(); i++) {
            if (bytes[from + i] != (byte) ascii.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Encodes to the format, flattening transparency onto white for formats without alpha (jpg, bmp) | 알파가 없는
     * 형식(jpg, bmp)은 투명 영역을 흰색으로 합성
     */
    private static byte[] encode(BufferedImage image, String format) throws IOException {
        var target = image;
        if (!format.equals("png") && !format.equals("gif") && (image.getColorModel().hasAlpha()
                || image.getType() == BufferedImage.TYPE_CUSTOM || image.getType() == BufferedImage.TYPE_USHORT_GRAY)) {
            target = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            var graphics = target.createGraphics();
            try {
                graphics.drawImage(grayAlphaToRgb(image), 0, 0, Color.WHITE, null);
            } finally {
                graphics.dispose();
            }
        }
        var out = new ByteArrayOutputStream();
        if (format.equals("jpg") || format.equals("jpeg") || format.equals("jfif")) {
            // An explicit quality: ImageIO's default (0.75) visibly blurs photos | 품질 지정: ImageIO 기본값(0.75)은 사진이 눈에 띄게 뭉개짐
            var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (var output = ImageIO.createImageOutputStream(out)) {
                var param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
                writer.setOutput(output);
                writer.write(null, new IIOImage(target, null, null), param);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        }
        if (!ImageIO.write(target, format, out)) {
            throw new IOException("Cannot write the image in this format: " + format);
        }
        return out.toByteArray();
    }
}
