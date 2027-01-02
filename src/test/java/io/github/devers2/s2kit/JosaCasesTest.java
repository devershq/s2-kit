package io.github.devers2.s2kit;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import io.github.devers2.s2util.core.S2StringUtil;
import io.github.devers2.s2util.json.S2JsonUtil;

/**
 * Java ({@code S2StringUtil.appendJosa}) and the browser ({@code s2.util/text.js}) choose Korean particles separately, so
 * this test and {@code src/test/js/s2.util.josa.test.mjs} read the same cases | 자바와 화면은 조사를 따로 고르므로, 이 시험과
 * {@code src/test/js/s2.util.josa.test.mjs} 가 같은 사례를 읽어 맞춰 봄
 */
class JosaCasesTest {

    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> cases(String name) throws IOException {
        try (var in = JosaCasesTest.class.getResourceAsStream("/josa-cases.json")) {
            return (Map<String, V>) S2JsonUtil.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)).get(name);
        }
    }

    @Test
    void javaChoosesTheParticlesInTheSharedCases() throws IOException {
        Map<String, List<String>> josa = cases("josa");
        int group = 0;
        for (List<String> words : JosaCasesTest.<List<String>>cases("words").values()) {
            for (String word : words) {
                for (var each : josa.entrySet()) {
                    for (String form : each.getKey().split("/")) {
                        assertEquals(word.strip() + each.getValue().get(group), S2StringUtil.appendJosa(word, form), word + " + " + form);
                    }
                }
            }
            group++;
        }
        assertEquals(4, group);
    }

    /** 영어도 고르게 했을 때. 읽는 소리를 짐작하는 규칙도 자바와 화면에 따로 있다 */
    @Test
    void javaChoosesTheParticlesAfterEnglishInTheSharedCases() throws IOException {
        Map<String, List<String>> josa = cases("josa");
        int group = 0;
        for (List<String> words : JosaCasesTest.<List<String>>cases("englishWords").values()) {
            for (String word : words) {
                for (var each : josa.entrySet()) {
                    for (String form : each.getKey().split("/")) {
                        assertEquals(word + each.getValue().get(group), S2StringUtil.appendJosa(word, form, true), word + " + " + form);
                    }
                }
            }
            group++;
        }
        assertEquals(3, group);
    }

    /** 자바의 조사 표에 조사를 더하면 이 시험이 실패해, 사례와 화면의 표에도 더하게 한다 */
    @Test
    void everyParticleOfTheJavaTableIsInTheSharedCases() throws Exception {
        var table = S2StringUtil.class.getDeclaredField("JOSA_RULES");
        table.setAccessible(true);
        Set<Object> missing = new TreeSet<>(((Map<?, ?>) table.get(null)).keySet());
        cases("josa").keySet().forEach(forms -> missing.removeAll(Arrays.asList(forms.split("/"))));
        assertEquals(Set.of(), missing);
    }
}
