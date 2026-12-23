/*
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
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.ToIntFunction;

import javax.imageio.ImageIO;

import io.github.devers2.s2util.exception.S2RuntimeException;

/**
 * A small drawing surface for server-made images such as link-preview cards (Open Graph {@code og:image}): background,
 * cover-fit photo, rounded boxes, text that wraps by words (Korean included) with an ellipsis, and PNG output.
 * Rendering hints are set for quality (antialiasing, fractional text metrics, bicubic scaling).
 * <p>
 * Fonts are not taken from the operating system, which differs between servers: load the font file shipped with the
 * application once ({@link #loadFont(InputStream)}) and keep it (a {@link Font} is immutable and thread-safe). A canvas is
 * not thread-safe; make one per image and call {@link #toPng()} (which also releases it).
 * </p>
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 서버가 그리는 이미지(링크 미리보기 카드 {@code og:image} 등)용 작은 그리기 판입니다. 바탕, 꽉 채운 사진, 둥근 상자, 낱말 단위로 줄을 바꾸고(한국어 포함)
 * 넘치면 말줄임표를 붙이는 글자, PNG 저장을 제공합니다. 품질용 렌더링 힌트(안티앨리어싱·글자 소수 간격·바이큐빅 확대축소)를 켜 둡니다.
 * <p>
 * 글꼴은 서버마다 다른 운영체제 글꼴을 쓰지 않고 애플리케이션에 함께 둔 글꼴 파일을 한 번 읽어({@link #loadFont(InputStream)}) 보관해 씁니다
 * ({@link Font} 는 바뀌지 않아 여러 스레드가 함께 써도 됩니다). 그리기 판은 스레드에 안전하지 않으므로 이미지마다 만들고 {@link #toPng()} 로 끝냅니다(자원도 놓음).
 * </p>
 *
 * <pre>{@code
 * Font black = S2Canvas.loadFont(getClass().getResourceAsStream("/fonts/Pretendard-Black.ttf"));
 * S2Canvas canvas = S2Canvas.create(1200, 630, Color.WHITE);
 * canvas.drawCover(coverBytes, 0, 0, 1200, 630).fill(new Color(255, 255, 255, 224));
 * int y = canvas.drawLines(canvas.wrap(title, black.deriveFont(76f), 1056, 2), black.deriveFont(76f), Color.BLACK, 72, 150, 1.2f);
 * byte[] png = canvas.toPng();
 * }</pre>
 *
 * @author devers2
 * @since 2026
 */
public final class S2Canvas {

    /** Ellipsis added to a line cut short | 줄이 잘릴 때 붙이는 말줄임표 */
    public static final String ELLIPSIS = "…";

    private final BufferedImage image;
    private final Graphics2D g;

    private S2Canvas(BufferedImage image) {
        this.image = image;
        this.g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /**
     * Creates an opaque canvas filled with {@code background}.
     * <p>
     * <b>[한국어 설명]</b> {@code background} 로 칠한 불투명 그리기 판을 만듭니다.
     * </p>
     *
     * @param width      Width in pixels | 너비(픽셀)
     * @param height     Height in pixels | 높이(픽셀)
     * @param background Background color | 바탕색
     * @return New canvas | 새 그리기 판
     */
    public static S2Canvas create(int width, int height, Color background) {
        if (width <= 0 || height <= 0 || (long) width * height > S2ImageUtil.MAX_PIXELS) {
            throw new IllegalArgumentException("Invalid canvas size: " + width + "x" + height);
        }
        S2Canvas canvas = new S2Canvas(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB));
        return canvas.fill(Objects.requireNonNull(background, "background"));
    }

    /**
     * Reads a TrueType/OpenType font file (TTF or OTF with TrueType outlines). Keep the result and derive sizes with
     * {@link Font#deriveFont(float)}.
     * <p>
     * <b>[한국어 설명]</b> TrueType/OpenType 글꼴 파일(TTF, 또는 TrueType 윤곽선의 OTF)을 읽습니다. 결과를 보관하고 크기는
     * {@link Font#deriveFont(float)} 로 만듭니다.
     * </p>
     *
     * @param in Font file (closed by this method) | 글꼴 파일(이 메서드가 닫음)
     * @return Font of size 1 | 크기 1 의 글꼴
     * @throws S2RuntimeException If the file cannot be read as a font | 글꼴로 읽을 수 없을 때
     */
    public static Font loadFont(InputStream in) {
        Objects.requireNonNull(in, "in");
        try (InputStream source = in) {
            return Font.createFont(Font.TRUETYPE_FONT, source);
        } catch (FontFormatException | IOException e) {
            throw new S2RuntimeException("Cannot read the font: " + e.getMessage(), e);
        }
    }

    /**
     * Fills the whole canvas (a translucent color covers what is already drawn, e.g. a white veil over a photo).
     * <p>
     * <b>[한국어 설명]</b> 판 전체를 칠합니다(반투명 색이면 이미 그린 것을 덮음 — 사진 위 흰 막 등).
     * </p>
     */
    public S2Canvas fill(Color color) {
        g.setColor(color);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        return this;
    }

    /**
     * Draws an image scaled to cover the box (keeping its ratio, cropping the overflow evenly), like CSS
     * {@code object-fit: cover}. Photos are turned upright per their EXIF orientation. Unreadable images are skipped.
     * <p>
     * <b>[한국어 설명]</b> 비율을 지킨 채 상자를 꽉 채우도록(넘치는 쪽은 가운데 기준으로 잘라) 그립니다 — CSS {@code object-fit: cover}. 휴대폰 사진은
     * EXIF 방향대로 바로 세웁니다. 읽을 수 없는 이미지는 건너뜁니다.
     * </p>
     *
     * @param imageBytes Image bytes (null skips) | 이미지 바이트(null 이면 건너뜀)
     */
    public S2Canvas drawCover(byte[] imageBytes, int x, int y, int width, int height) {
        if (imageBytes == null) {
            return this;
        }
        try {
            // 풀기 전에 선언된 크기부터 본다: 작은 파일이 거대한 크기로 메모리를 쓰지 못하게 (못 읽거나 너무 크면 IOException)
            return drawCover(S2ImageUtil.readUpright(imageBytes), x, y, width, height);
        } catch (IOException e) {
            return this;
        }
    }

    /** @see #drawCover(byte[], int, int, int, int) */
    public S2Canvas drawCover(BufferedImage src, int x, int y, int width, int height) {
        double scale = Math.max((double) width / src.getWidth(), (double) height / src.getHeight());
        int w = (int) Math.ceil(src.getWidth() * scale);
        int h = (int) Math.ceil(src.getHeight() * scale);
        java.awt.Shape clip = g.getClip();
        g.clipRect(x, y, width, height);
        g.setComposite(AlphaComposite.SrcOver);
        g.drawImage(src, x + (width - w) / 2, y + (height - h) / 2, w, h, null);
        g.setClip(clip);
        return this;
    }

    /**
     * Fills a rounded rectangle, optionally with a border inside it.
     * <p>
     * <b>[한국어 설명]</b> 둥근 사각형을 칠합니다(테두리는 안쪽으로, 없으면 null).
     * </p>
     *
     * @param radius      Corner radius (height/2 makes a pill) | 모서리 반지름(높이/2 면 알약 모양)
     * @param border      Border color or null | 테두리 색 또는 null
     * @param borderWidth Border width | 테두리 두께
     */
    public S2Canvas roundRect(float x, float y, float width, float height, float radius, Color fill, Color border,
            float borderWidth) {
        RoundRectangle2D shape = new RoundRectangle2D.Float(x, y, width, height, radius * 2, radius * 2);
        if (fill != null) {
            g.setColor(fill);
            g.fill(shape);
        }
        if (border != null && borderWidth > 0) {
            float half = borderWidth / 2;
            g.setColor(border);
            g.setStroke(new java.awt.BasicStroke(borderWidth));
            g.draw(new RoundRectangle2D.Float(x + half, y + half, width - borderWidth, height - borderWidth,
                    Math.max(0, radius * 2 - borderWidth), Math.max(0, radius * 2 - borderWidth)));
        }
        return this;
    }

    /**
     * Width of {@code text} in {@code font}, in pixels.
     * <p>
     * <b>[한국어 설명]</b> {@code font} 로 쓴 {@code text} 의 너비(픽셀).
     * </p>
     */
    public int textWidth(String text, Font font) {
        return (int) Math.ceil(font.getStringBounds(text, g.getFontRenderContext()).getWidth());
    }

    /**
     * Draws one line of text with its baseline at {@code baselineY}.
     * <p>
     * <b>[한국어 설명]</b> 글자 한 줄을 그립니다(기준선이 {@code baselineY}).
     * </p>
     *
     * @return Width drawn | 그린 너비
     */
    public int text(String text, Font font, Color color, float x, float baselineY) {
        g.setFont(font);
        g.setColor(color);
        g.drawString(text, x, baselineY);
        return textWidth(text, font);
    }

    /**
     * Draws lines (from {@link #wrap}) starting with the first line's top at {@code topY}.
     * <p>
     * <b>[한국어 설명]</b> 줄 목록({@link #wrap} 결과)을 첫 줄 윗변이 {@code topY} 가 되도록 그립니다.
     * </p>
     *
     * @param lineHeight Line height as a multiple of the font size (e.g. 1.2) | 줄 높이(글자 크기의 배수, 예 1.2)
     * @return Y below the last line | 마지막 줄 아래 Y
     */
    public float drawLines(List<String> lines, Font font, Color color, float x, float topY, float lineHeight) {
        float step = font.getSize2D() * lineHeight;
        float ascent = font.getLineMetrics("가", g.getFontRenderContext()).getAscent();
        float baseline = topY + (step - font.getSize2D()) / 2 + ascent;
        for (String line : lines) {
            text(line, font, color, x, baseline);
            baseline += step;
        }
        return topY + step * lines.size();
    }

    /**
     * Wraps text to lines no wider than {@code maxWidth}, measured in {@code font}.
     * <p>
     * <b>[한국어 설명]</b> {@code font} 로 잰 너비가 {@code maxWidth} 를 넘지 않게 줄을 나눕니다.
     * </p>
     *
     * @see #wrap(String, ToIntFunction, int, int)
     */
    public List<String> wrap(String text, Font font, int maxWidth, int maxLines) {
        return wrap(text, s -> textWidth(s, font), maxWidth, maxLines);
    }

    /**
     * Wraps text by words, like CSS {@code word-break: keep-all} (Korean words are not split): a word is broken by
     * characters only when it alone is wider than a line. Line breaks in the text are kept. When the text needs more
     * than {@code maxLines}, the last line ends with {@link #ELLIPSIS}.
     * <p>
     * <b>[한국어 설명]</b> CSS {@code word-break: keep-all} 처럼 낱말 단위로 줄을 나눕니다(한국어 낱말을 쪼개지 않음). 한 낱말이 한 줄보다 길 때만 글자 단위로
     * 나눕니다. 글 안의 줄바꿈은 지킵니다. {@code maxLines} 를 넘으면 마지막 줄 끝에 {@link #ELLIPSIS} 를 붙입니다.
     * </p>
     *
     * @param width    Measures a string's width | 문자열 너비를 재는 함수
     * @param maxLines At least 1 | 1 이상
     * @return Lines (empty for blank text) | 줄 목록(빈 글이면 빈 목록)
     */
    public static List<String> wrap(String text, ToIntFunction<String> width, int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank() || maxLines < 1) {
            return lines;
        }
        boolean cut = false;
        outer:
        for (String paragraph : text.strip().split("\\R")) {
            String line = "";
            for (String word : paragraph.strip().split("\\s+")) {
                if (word.isEmpty()) {
                    continue;
                }
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (width.applyAsInt(candidate) <= maxWidth) {
                    line = candidate;
                    continue;
                }
                if (!line.isEmpty()) {
                    lines.add(line);
                    if (lines.size() == maxLines) {
                        cut = true;
                        break outer;
                    }
                }
                // 한 낱말이 한 줄보다 길면 글자 단위로 나눈다
                line = "";
                for (int i = 0; i < word.length();) {
                    int cp = word.codePointAt(i);
                    String next = line + new String(Character.toChars(cp));
                    if (!line.isEmpty() && width.applyAsInt(next) > maxWidth) {
                        lines.add(line);
                        if (lines.size() == maxLines) {
                            cut = true;
                            break outer;
                        }
                        line = new String(Character.toChars(cp));
                    } else {
                        line = next;
                    }
                    i += Character.charCount(cp);
                }
            }
            if (!line.isEmpty()) {
                if (lines.size() == maxLines) {
                    cut = true;
                    break;
                }
                lines.add(line);
            }
        }
        if (cut && !lines.isEmpty()) {
            int last = lines.size() - 1;
            String line = lines.get(last);
            while (!line.isEmpty() && width.applyAsInt(line + ELLIPSIS) > maxWidth) {
                line = line.substring(0, line.offsetByCodePoints(line.length(), -1)).stripTrailing();
            }
            lines.set(last, line + ELLIPSIS);
        }
        return lines;
    }

    /** The drawn image (keeps the canvas usable) | 그린 이미지(그리기 판은 계속 쓸 수 있음) */
    public BufferedImage image() {
        return image;
    }

    /** For drawing not covered here | 여기에 없는 그리기용 */
    public Graphics2D graphics() {
        return g;
    }

    /**
     * Encodes the image as PNG and releases the canvas.
     * <p>
     * <b>[한국어 설명]</b> PNG 로 저장한 바이트를 돌려주고 그리기 판을 놓습니다.
     * </p>
     *
     * @return PNG bytes | PNG 바이트
     */
    public byte[] toPng() {
        g.dispose();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new S2RuntimeException("Cannot encode PNG: " + e.getMessage(), e);
        }
    }
}
