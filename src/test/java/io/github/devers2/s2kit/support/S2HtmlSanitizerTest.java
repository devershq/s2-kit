package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** S2HtmlSanitizer — 에디터 HTML 을 허용 목록으로 정리(XSS 방지). */
class S2HtmlSanitizerTest {

    private final S2HtmlSanitizer sanitizer = S2HtmlSanitizer.editor("/files/");

    @Test
    void 허용한_서식은_남긴다() {
        String html = "<h2>제목</h2><p><strong>굵게</strong> <em>기울임</em></p><ul><li>하나</li></ul><blockquote><p>인용</p></blockquote>";
        assertEquals(html, sanitizer.sanitize(html));
    }

    @Test
    void 스크립트와_이벤트_속성을_지운다() {
        String out = sanitizer.sanitize("<p onclick=\"alert(1)\">글<script>alert(1)</script></p><img src=x onerror=alert(1)>");
        assertFalse(out.contains("script"));
        assertFalse(out.contains("onclick"));
        assertFalse(out.contains("onerror"));
        assertTrue(out.contains("<p>글</p>"));
    }

    @Test
    void 링크는_안전한_주소만_rel_을_붙인다() {
        assertEquals("<p><a href=\"https://example.com\" rel=\"nofollow noopener ugc\">링크</a></p>",
                sanitizer.sanitize("<p><a href=\"https://example.com\" target=\"_blank\">링크</a></p>"));
        assertEquals("<p><a rel=\"nofollow noopener ugc\">나쁜</a></p>", sanitizer.sanitize("<p><a href=\"javascript:alert(1)\">나쁜</a></p>"));
    }

    @Test
    void 이미지는_허용한_접두어만() {
        assertEquals("<p><img src=\"/files/a.jpg\" alt=\"사진\"></p>", sanitizer.sanitize("<p><img src=\"/files/a.jpg\" alt=\"사진\"></p>"));
        assertEquals("<p></p>", sanitizer.sanitize("<p><img src=\"https://tracker.example/p.gif\"></p>"));
        assertEquals("<p></p>", sanitizer.sanitize("<p><img src=\"data:image/png;base64,AAAA\"></p>"));
        assertEquals("<p></p>", S2HtmlSanitizer.editor().sanitize("<p><img src=\"/files/a.jpg\"></p>"));
    }

    @Test
    void 허용하지_않은_태그는_글자만_남긴다() {
        assertEquals("큰 제목<p>본문</p>", sanitizer.sanitize("<h1 style=\"color:red\">큰 제목</h1><p>본문</p>"));
        assertEquals("", sanitizer.sanitize(null));
    }

    @Test
    void 글자만_뽑는다() {
        assertEquals("제목 본문 하나", sanitizer.toPlainText("<h2>제목</h2><p>본문</p><ul><li>하나</li></ul>"));
    }

    @Test
    void 글자_수는_에디터가_보여_주는_수와_같다() {
        // 14 는 tools/editor-bundle/verify-legacy.mjs 가 같은 HTML 로 에디터에서 확인하는 수
        assertEquals(14, sanitizer.countCharacters("<p>가나다</p><p>라마<br>바</p><ul><li><p>사아</p></li><li><p>자</p></li></ul><img src=\"/files/x.png\"><p>차 카</p>"));
        assertEquals(4, sanitizer.countCharacters("<p>&lt;&amp;&nbsp; </p>"));
        assertEquals(0, sanitizer.countCharacters("<p></p>"));
        assertEquals(0, sanitizer.countCharacters(null));
    }
}
