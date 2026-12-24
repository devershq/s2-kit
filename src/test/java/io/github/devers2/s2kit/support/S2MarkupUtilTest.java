package io.github.devers2.s2kit.support;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * Tag content removal with nesting and unclosed tags.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 중첩·미종료 태그가 있을 때의 태그 내용 제거를 확인합니다.
 */
class S2MarkupUtilTest {

    @Test
    void removesNestedAndUnclosedTags() {
        assertEquals("a<p>b</p>c", S2MarkupUtil.removeTagContent("a<div x=\"1\"><div>in</div>out</div><p>b</p>c", "div"));
        assertEquals("safe ", S2MarkupUtil.removeTagContent("safe <script>alert(1)", "script"));
        assertEquals("x", S2MarkupUtil.removeTagContent("x<SCRIPT>a</script >", "script"));
        assertEquals("keep</script>", S2MarkupUtil.removeTagContent("keep</script>", "script"));
    }

    @Test
    void topLevelTag() {
        assertTrue(S2MarkupUtil.isTopLevelTag("<html><body><html></html></body></html>", "html"));
        assertFalse(S2MarkupUtil.isTopLevelTag("<html></html><p/>", "html"));
        assertEquals("<b>x</b>", S2MarkupUtil.removeTopLevelTag("<html lang=\"ko\"><b>x</b></html>", "html"));
    }

    // img 처럼 닫는 태그가 없는 요소를 닫히지 않은 태그로 보아 뒤의 본문을 모두 지웠다
    @Test
    void voidTagsAreRemovedAlone() {
        assertEquals("<p>ab</p>c", S2MarkupUtil.removeTagContent("<p>a<IMG src=\"x\">b</p><img/>c", "img"));
        assertEquals("ab", S2MarkupUtil.removeTagContent("a<br>b", "BR"));
    }

    @Test
    void incompleteTagsAreRemovedInOnePass() {
        assertEquals("ab<div>c</div>de", S2MarkupUtil.removeIncompleteTag("a</div>b<div>c</div>d</div><div>e", "div"));
        assertEquals("<div><div>x</div>y", S2MarkupUtil.removeIncompleteTag("<div><div>x</div>y</div>", "div"));
        assertEquals("plain", S2MarkupUtil.removeIncompleteTag("plain", "div"));
        // '>' 가 빠진 여는 태그가 섞여 있어도 앞의 여는 태그와 닫는 태그는 쌍이다
        assertEquals("<b>x<b</b>y", S2MarkupUtil.removeIncompleteTag("<b>x<b</b>y</b>", "b"));
        var many = "<div>".repeat(100_000);
        org.junit.jupiter.api.Assertions.assertTimeout(java.time.Duration.ofSeconds(5),
                () -> assertEquals("", S2MarkupUtil.removeIncompleteTag(many, "div")));
    }
}
