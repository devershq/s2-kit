package io.github.devers2.s2kit.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.resource.ResourceUrlEncodingFilter;
import org.springframework.web.servlet.resource.ResourceUrlProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.mock.web.MockServletContext;

/** 지문 주소로 s2-kit 브라우저 파일 내보내기(S2StaticResources·S2StaticResourcesConfiguration) */
class S2StaticResourcesTest {

    @Configuration
    @EnableWebMvc
    @Import(S2StaticResourcesConfiguration.class)
    static class App {
    }

    /** setProperty 를 쓰지 않는다 — 받는 타입이 버전마다 달라(6.0 은 String, 7 은 Object) 다른 버전에서 실행하면 깨진다(spring60Test·spring7Test) */
    private static MockEnvironment environment(String name, Object value) {
        MockEnvironment env = new MockEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("test", Map.of(name, value)));
        return env;
    }

    private static AnnotationConfigWebApplicationContext context(MockEnvironment env) {
        AnnotationConfigWebApplicationContext ctx = new AnnotationConfigWebApplicationContext();
        ctx.setEnvironment(env);
        ctx.setServletContext(new MockServletContext());
        ctx.register(App.class);
        ctx.refresh();
        return ctx;
    }

    private static String cacheControl(MockMvc mvc, String path, int status) throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.get(path)).andReturn();
        assertEquals(status, r.getResponse().getStatus(), path);
        return r.getResponse().getHeader("Cache-Control");
    }

    @Test
    void 지문은_경로와_내용으로_정해지고_하나라도_바뀌면_달라진다() {
        Map<String, byte[]> a = Map.of("js/a.js", "A".getBytes(StandardCharsets.UTF_8), "js/b.js", "B".getBytes(StandardCharsets.UTF_8));
        String fp = S2StaticResources.fingerprint(a);
        assertEquals(S2StaticResources.FINGERPRINT_LENGTH, fp.length());
        assertTrue(fp.matches("[0-9a-f]+"));
        assertEquals(fp, S2StaticResources.fingerprint(Map.of("js/b.js", "B".getBytes(StandardCharsets.UTF_8), "js/a.js", "A".getBytes(StandardCharsets.UTF_8))));
        assertNotEquals(fp, S2StaticResources.fingerprint(Map.of("js/a.js", "A".getBytes(StandardCharsets.UTF_8), "js/b.js", "B2".getBytes(StandardCharsets.UTF_8))));
        assertNotEquals(fp, S2StaticResources.fingerprint(Map.of("js/a.js", "A".getBytes(StandardCharsets.UTF_8), "js/c.js", "B".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void 클래스패스의_s2_kit_파일을_찾고_없는_라이브러리는_예전_주소() {
        S2StaticResources r = S2StaticResources.scan(null, List.of("s2-kit", "no-such-lib", "../bad"));
        assertEquals(List.of("s2-kit"), r.libraries());
        assertEquals("/s2-kit/" + r.fingerprint("s2-kit") + "/", r.base("s2-kit"));
        assertFalse(r.isFromJar("s2-kit")); // 시험은 빌드 폴더에서 읽는다
        assertNull(r.fingerprint("no-such-lib"));
        assertEquals("/no-such-lib/", r.base("no-such-lib"));
    }

    @Test
    void 지문_주소는_1년_캐시_예전_주소는_no_cache_모르는_지문은_404_no_store() throws Exception {
        try (AnnotationConfigWebApplicationContext ctx = context(environment("s2.kit.web.static.immutable", "true"))) {
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
            S2StaticResources r = ctx.getBean(S2StaticResources.class);
            String base = r.base("s2-kit");
            assertEquals("max-age=31536000, public, immutable", cacheControl(mvc, base + "js/s2.util.js", 200));
            assertEquals("max-age=31536000, public, immutable", cacheControl(mvc, base + "js/s2.date.js", 200)); // s2.util.js 의 상대 import 도 같은 지문 아래
            assertEquals("no-cache", cacheControl(mvc, "/s2-kit/js/s2.util.js", 200));
            assertEquals("no-store", cacheControl(mvc, "/s2-kit/0000000000/js/s2.util.js", 404));
            assertEquals("no-store", cacheControl(mvc, base + "js/no-such-file.js", 404));

            ResourceUrlProvider urls = ctx.getBean(ResourceUrlProvider.class);
            assertEquals(base + "js/s2.util.js", urls.getForLookupPath("/s2-kit/js/s2.util.js"));
            assertNull(urls.getForLookupPath("/s2-kit/0000000000/js/s2.util.js")); // 없는 파일 — 주소를 바꾸지 않는다
        }
    }

    @Test
    void 폴더에서_온_파일이나_DevTools_면_지문_주소도_no_cache() throws Exception {
        // 시험의 파일은 빌드 폴더에서 온다(로컬 소스 빌드와 같음) — 앱이 도는 중에 바뀔 수 있다
        try (AnnotationConfigWebApplicationContext ctx = context(new MockEnvironment())) {
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
            assertEquals("no-cache", cacheControl(mvc, ctx.getBean(S2StaticResources.class).base("s2-kit") + "js/s2.util.js", 200));
        }
        try (AnnotationConfigWebApplicationContext ctx = context(environment("spring.web.resources.chain.cache", "false"))) {
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
            assertEquals("no-cache", cacheControl(mvc, ctx.getBean(S2StaticResources.class).base("s2-kit") + "js/s2.util.js", 200));
        }
    }

    /** 화면 대신 — 템플릿·JSP 가 하듯 response.encodeURL 로 주소를 만든다 */
    @RestController
    static class Page {
        @GetMapping("/page")
        String page(HttpServletResponse response) {
            return response.encodeURL("/s2-kit/js/s2.util.js") + " " + response.encodeURL("/s2-util/js/no-such.js");
        }
    }

    @Configuration
    @EnableWebMvc
    @Import({ S2StaticResourcesConfiguration.class, Page.class })
    static class PlainSpringApp {
    }

    @Test
    void Boot_없는_Spring_MVC_도_Import_와_ResourceUrlEncodingFilter_로_주소가_지문_주소로_바뀐다() throws Exception {
        AnnotationConfigWebApplicationContext ctx = new AnnotationConfigWebApplicationContext();
        ctx.setEnvironment(new MockEnvironment());
        ctx.setServletContext(new MockServletContext());
        ctx.register(PlainSpringApp.class);
        ctx.refresh();
        try (ctx) {
            String base = ctx.getBean(S2StaticResources.class).base("s2-kit");
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(ctx).addFilters(new ResourceUrlEncodingFilter()).build();
            String body = mvc.perform(MockMvcRequestBuilders.get("/page")).andReturn().getResponse().getContentAsString();
            assertEquals(base + "js/s2.util.js /s2-util/js/no-such.js", body); // 없는 파일은 그대로
            // 필터가 없으면 바뀌지 않는다(Boot 는 spring.web.resources.chain.enabled=true 일 때 이 필터를 등록)
            MockMvc plain = MockMvcBuilders.webAppContextSetup(ctx).build();
            assertEquals("/s2-kit/js/s2.util.js /s2-util/js/no-such.js",
                    plain.perform(MockMvcRequestBuilders.get("/page")).andReturn().getResponse().getContentAsString());
        }
    }

    @Test
    void 끄면_등록하지_않는다() {
        try (AnnotationConfigWebApplicationContext ctx = context(environment("s2.kit.web.static.enabled", "false"))) {
            assertTrue(ctx.getBeansOfType(S2StaticResources.class).isEmpty());
        }
    }
}
