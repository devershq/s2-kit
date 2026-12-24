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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** File signatures for {@link S2FileUtil#detectExtension} | 파일 서명 판별 */
final class S2FileSignature {

    private static final byte[] PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final List<String> OLE_NAMES = List.of("\u0005HwpSummaryInformation", "FileHeader", "WordDocument",
            "Workbook", "Book", "PowerPoint Document");
    private static final int OLE_ENTRY_SIZE = 128;

    private static final int ZIP_END = 0x06054b50;
    private static final int ZIP64_LOCATOR = 0x07064b50;
    private static final int ZIP64_END = 0x06064b50;
    private static final int ZIP_ENTRY = 0x02014b50;

    private S2FileSignature() {
    }

    static String fromHead(byte[] b) {
        var pdf = indexOf(b, PDF);
        if (pdf >= 0 && pdf < 1024) {
            return "pdf";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (b.length >= 4 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') {
            return "gif";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E'
                && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        if (b.length >= 4 && ((b[0] == 'I' && b[1] == 'I' && b[2] == 42 && b[3] == 0)
                || (b[0] == 'M' && b[1] == 'M' && b[2] == 0 && b[3] == 42))) {
            return "tif";
        }
        if (b.length >= 14 && b[0] == 'B' && b[1] == 'M') {
            return "bmp";
        }
        var text = new String(b, 0, Math.min(b.length, 1024), StandardCharsets.UTF_8).replace("\uFEFF", "")
                .stripLeading().toLowerCase(java.util.Locale.ROOT);
        if (text.startsWith("{\\rtf")) {
            return "rtf";
        }
        if (text.startsWith("<svg") || (text.startsWith("<?xml") && text.contains("<svg"))) {
            return "svg";
        }
        if (text.startsWith("<!doctype html") || text.startsWith("<html")) {
            return "html";
        }
        return "";
    }

    /**
     * 메모리의 ZIP 을 끝의 목록(central directory)만 읽어 판별한다. 앞에서부터 차례로 읽으면 항목을 건너뛸 때도 압축을 모두 풀어,
     * 작은 압축 폭탄이 CPU 를 오래 쓰게 할 수 있다.
     */
    static String fromZipDirectory(byte[] content) throws IOException {
        var zip = java.nio.ByteBuffer.wrap(content).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        var end = content.length - 22;
        var lowest = Math.max(0, end - 0xFFFF); // 뒤에 붙는 주석은 최대 65535 바이트
        while (end >= lowest && zip.getInt(end) != ZIP_END) {
            end--;
        }
        if (end < lowest) {
            return ""; // 목록이 없는 깨진 ZIP
        }
        try {
            var directoryEnd = (long) end;
            var size = zip.getInt(end + 12) & 0xFFFFFFFFL;
            var offset = zip.getInt(end + 16) & 0xFFFFFFFFL;
            if (end >= 20 && zip.getInt(end - 20) == ZIP64_LOCATOR && (size == 0xFFFFFFFFL || offset == 0xFFFFFFFFL)) {
                directoryEnd = zip.getLong(end - 12);
                var zip64End = Math.toIntExact(directoryEnd);
                if (zip.getInt(zip64End) != ZIP64_END) {
                    return "";
                }
                size = zip.getLong(zip64End + 40);
                offset = zip.getLong(zip64End + 48);
            }
            var pos = Math.toIntExact(directoryEnd - size);
            var prefix = pos - offset; // ZIP 앞에 다른 데이터가 붙어 있으면 그만큼 밀려 있다
            var names = new StringBuilder();
            String mimetype = null;
            while (pos + 46 <= directoryEnd && zip.getInt(pos) == ZIP_ENTRY) {
                var nameLength = zip.getShort(pos + 28) & 0xFFFF;
                // 비교하는 이름은 모두 ASCII 라 이름의 문자 집합을 가리지 않는다
                var name = new String(content, pos + 46, nameLength, StandardCharsets.ISO_8859_1);
                names.append(name).append('\n');
                if (name.equals("mimetype")) {
                    mimetype = firstText(content, Math.toIntExact((zip.getInt(pos + 42) & 0xFFFFFFFFL) + prefix));
                }
                pos += 46 + nameLength + (zip.getShort(pos + 30) & 0xFFFF) + (zip.getShort(pos + 32) & 0xFFFF);
            }
            return fromZip(names.toString(), mimetype);
        } catch (IndexOutOfBoundsException | ArithmeticException | IllegalArgumentException e) {
            return ""; // 크기·위치가 파일을 벗어나는 깨진 ZIP
        }
    }

    /** 주어진 위치에서 시작하는 항목 내용의 앞부분 */
    private static String firstText(byte[] content, int offset) throws IOException {
        var from = new java.io.ByteArrayInputStream(content, offset, content.length - offset);
        try (var in = new java.util.zip.ZipInputStream(from, StandardCharsets.ISO_8859_1)) {
            return in.getNextEntry() == null ? null : new String(in.readNBytes(200), StandardCharsets.US_ASCII).trim();
        }
    }

    /** Office Open XML, OpenDocument and HWPX by their entries | 압축 항목으로 구분 */
    static String fromZip(String names, String mimetype) {
        if (mimetype != null) {
            switch (mimetype) {
            case "application/hwp+zip" -> {
                return "hwpx";
            }
            case "application/vnd.oasis.opendocument.text" -> {
                return "odt";
            }
            case "application/vnd.oasis.opendocument.spreadsheet" -> {
                return "ods";
            }
            case "application/vnd.oasis.opendocument.presentation" -> {
                return "odp";
            }
            default -> {
                // Other zip files: look at the entries | 그 외: 항목을 봄
            }
            }
        }
        // 항목 이름은 줄마다 하나이므로 줄 첫머리만 보아 루트 항목만 맞춘다(예: "keyword/" 는 제외).
        var lines = "\n" + names;
        if (lines.contains("\nword/")) {
            return "docx";
        }
        if (lines.contains("\nxl/")) {
            return "xlsx";
        }
        if (lines.contains("\nppt/")) {
            return "pptx";
        }
        if (lines.contains("\nContents/section") || lines.contains("\nContents/content.hpf")
                || lines.contains("\nversion.xml\n")) {
            return "hwpx";
        }
        return "zip";
    }

    /**
     * Word, Excel, PowerPoint 97-2003 and HWP 5 by stream names (UTF-16) | 스트림 이름(UTF-16)으로 구분
     * <p>
     * 이름은 128 바이트 경계에서 시작하는 목록 항목에서만 찾는다. 파일 전체에서 글자로 찾으면 본문에 "FileHeader"·"Book" 이 적힌 문서를
     * 잘못 판별한다.
     */
    static String fromOle(InputStream in) throws IOException {
        var buffer = new byte[64 * 1024];
        var found = new java.util.HashSet<String>();
        int read;
        while ((read = in.readNBytes(buffer, 0, buffer.length)) > 0) {
            for (var entry = 0; entry + OLE_ENTRY_SIZE <= read; entry += OLE_ENTRY_SIZE) {
                // 항목: 이름(64 바이트), 끝의 NUL 을 포함한 이름 길이(2 바이트), 종류(1 저장소, 2 스트림, 5 루트)
                var length = (buffer[entry + 64] & 0xFF) | (buffer[entry + 65] & 0xFF) << 8;
                if (buffer[entry + 66] == 2 && length > 2 && length <= 64) {
                    var name = new String(buffer, entry, length - 2, StandardCharsets.UTF_16LE);
                    if (OLE_NAMES.contains(name)) {
                        found.add(name);
                    }
                }
            }
        }
        if (found.contains("FileHeader") || found.contains("\u0005HwpSummaryInformation")) {
            return "hwp";
        }
        return found.contains("WordDocument") ? "doc" : found.contains("PowerPoint Document") ? "ppt"
                : found.contains("Workbook") || found.contains("Book") ? "xls" : "";
    }

    static boolean isZip(byte[] b) {
        return b.length >= 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4;
    }

    static boolean isOle(byte[] b) {
        return b.length >= 8 && (b[0] & 0xFF) == 0xD0 && (b[1] & 0xFF) == 0xCF && (b[2] & 0xFF) == 0x11
                && (b[3] & 0xFF) == 0xE0 && (b[4] & 0xFF) == 0xA1 && (b[5] & 0xFF) == 0xB1 && (b[6] & 0xFF) == 0x1A
                && (b[7] & 0xFF) == 0xE1;
    }

    private static int indexOf(byte[] data, byte[] pattern) {
        outer: for (int i = 0; i <= data.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
