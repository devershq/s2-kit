/*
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
 */
package io.github.devers2.s2kit.support;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

/**
 * Cleans user HTML (from a rich text editor such as {@code s2.editor.js}) down to an allow-list of tags and
 * attributes, so stored HTML cannot run scripts (XSS). Built on jsoup {@link Safelist}.
 * <ul>
 * <li>{@link #editor(String...)}: the editor preset — paragraphs, line breaks, bold/italic/underline/strike, headings
 * h2·h3, lists, blockquote, code, horizontal rule, links and images.</li>
 * <li>Links keep only {@code http}, {@code https} and {@code mailto}, and get {@code rel="nofollow noopener ugc"}.</li>
 * <li>Images keep only a {@code src} that starts with one of the given prefixes (your own upload URLs), so
 * outside images (tracking pixels, {@code data:} blobs) are removed.</li>
 * </ul>
 *
 * <pre>{@code
 * S2HtmlSanitizer sanitizer = S2HtmlSanitizer.editor("/files/");
 * String safe = sanitizer.sanitize(requestHtml);   // store this
 * String text = sanitizer.toPlainText(safe);       // for search, meta description
 * int length = sanitizer.countCharacters(safe);    // same count as the editor shows
 * }</pre>
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 사용자 HTML(예: {@code s2.editor.js} 같은 서식 에디터)을 허용한 태그·속성만 남도록 정리해, 저장한 HTML 이 스크립트를 실행하지 못하게 한다(XSS 방지).
 * jsoup {@link Safelist} 기반.
 * <ul>
 * <li>{@link #editor(String...)}: 에디터 기본 정책 — 문단·줄바꿈·굵게/기울임/밑줄/취소선·소제목 h2·h3·목록·인용·코드·가로줄·링크·이미지.</li>
 * <li>링크는 {@code http}·{@code https}·{@code mailto} 만 남기고 {@code rel="nofollow noopener ugc"} 를 붙인다.</li>
 * <li>이미지는 {@code src} 가 지정한 접두어(이 서비스의 업로드 주소)로 시작할 때만 남긴다 — 바깥 이미지(추적 픽셀, {@code data:} 덩어리)는 지운다.</li>
 * </ul>
 * 인스턴스는 바뀌지 않으므로 상수나 Spring 빈으로 한 번 만들어 여러 스레드가 함께 쓴다.
 */
public final class S2HtmlSanitizer {

    /** 링크에 붙이는 rel — 검색 순위 넘기지 않음·새 창 보안·사용자 글 표시 */
    public static final String LINK_REL = "nofollow noopener ugc";

    private static final Pattern DOT_ESCAPE = Pattern.compile("%2e", Pattern.CASE_INSENSITIVE);

    /** 글자가 없어도 에디터가 1자로 세는 태그 */
    private static final Set<String> COUNTED_AS_ONE = Set.of("br", "img", "hr");

    private final Safelist safelist;
    private final List<String> imageSrcPrefixes;

    private S2HtmlSanitizer(Safelist safelist, List<String> imageSrcPrefixes) {
        this.safelist = safelist;
        this.imageSrcPrefixes = imageSrcPrefixes;
    }

    /**
     * The editor preset.
     *
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 에디터 기본 정책.
     *
     * @param imageSrcPrefixes Allowed image {@code src} prefixes such as {@code "/files/"}; none removes all images |
     *                         허용할 이미지 {@code src} 접두어(예: {@code "/files/"}). 없으면 이미지를 모두 지운다
     * @return A sanitizer | 정리기
     */
    public static S2HtmlSanitizer editor(String... imageSrcPrefixes) {
        Safelist safelist = Safelist.none()
                .addTags("p", "br", "strong", "b", "em", "i", "u", "s", "h2", "h3", "ul", "ol", "li", "blockquote",
                        "code", "pre", "hr", "a", "img")
                .addAttributes("a", "href")
                .addProtocols("a", "href", "http", "https", "mailto")
                .addEnforcedAttribute("a", "rel", LINK_REL)
                .addAttributes("img", "src", "alt", "width", "height");
        return new S2HtmlSanitizer(safelist,
                List.of(imageSrcPrefixes == null ? new String[0] : imageSrcPrefixes).stream().filter(Objects::nonNull)
                        .filter(p -> !p.isBlank()).toList());
    }

    /**
     * Cleans the HTML. Disallowed tags are removed but their text is kept; disallowed attributes are dropped.
     *
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * HTML 을 정리한다. 허용하지 않은 태그는 지우되 안의 글자는 남기고, 허용하지 않은 속성은 버린다.
     *
     * @param html User HTML (null → empty) | 사용자 HTML (null 이면 빈 문자열)
     * @return Safe HTML body fragment | 안전한 HTML 본문 조각
     */
    public String sanitize(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Document dirty = Jsoup.parseBodyFragment(html);
        Document clean = new Cleaner(safelist).clean(dirty);
        for (Element img : clean.select("img")) {
            String src = img.attr("src").strip();
            if (imageSrcPrefixes.stream().noneMatch(src::startsWith) || leavesPrefix(src)) {
                img.remove();
            }
        }
        clean.outputSettings().prettyPrint(false);
        return clean.body().html();
    }

    /**
     * 접두어는 맞지만 브라우저가 다른 곳으로 읽는 주소인지: 다른 사이트({@code //}), 역슬래시({@code /} 로 읽힘), 제어 문자(탭·줄바꿈은 지워짐),
     * 경로의 {@code ..}·{@code .}({@code %2e} 포함).
     */
    private static boolean leavesPrefix(String src) {
        if (src.startsWith("//") || src.indexOf('\\') >= 0 || src.chars().anyMatch(Character::isISOControl)) {
            return true;
        }
        var path = src.split("[?#]", 2)[0];
        for (var segment : path.split("/")) {
            var plain = DOT_ESCAPE.matcher(segment).replaceAll(".");
            if (plain.equals("..") || plain.equals(".")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Plain text of the HTML (tags removed, whitespace collapsed) — for search, previews and meta descriptions.
     *
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * HTML 의 글자만(태그를 지우고 공백을 하나로) — 검색·미리 보기·meta description 용.
     *
     * @param html HTML (null → empty) | HTML (null 이면 빈 문자열)
     * @return Plain text | 글자
     */
    public String toPlainText(String html) {
        return html == null || html.isBlank() ? "" : Jsoup.parseBodyFragment(html).text();
    }

    /**
     * Number of characters without formatting, counted as {@code s2.editor.js} counts them — for checking the editor's
     * {@code maxLength} on the server. Line breaks, images and horizontal rules count as one each, and the breaks between
     * paragraphs do not count. {@link #toPlainText(String)} puts a space between paragraphs, so its length is larger than the
     * number the user sees.
     *
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 서식을 뺀 글자 수. {@code s2.editor.js} 가 세어 보여 주는 수와 같아, 에디터의 {@code maxLength} 를 서버에서 확인할 때 쓴다.
     * 줄바꿈·사진·가로줄은 1자로 세고 문단 사이는 세지 않는다. {@link #toPlainText(String)} 는 문단 사이에 공백을 넣으므로 그 길이는
     * 사용자가 보는 수보다 크다.
     *
     * @param html HTML from the editor (null → 0) | 에디터가 만든 HTML (null 이면 0)
     * @return Number of characters | 글자 수
     */
    public int countCharacters(String html) {
        if (html == null || html.isBlank()) {
            return 0;
        }
        return Jsoup.parseBodyFragment(html).body().nodeStream()
                .mapToInt(node -> node instanceof TextNode text ? text.getWholeText().length() : COUNTED_AS_ONE.contains(node.normalName()) ? 1 : 0)
                .sum();
    }
}
