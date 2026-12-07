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
package io.github.devers2.s2kit.spring;

import java.time.Duration;
import java.util.Arrays;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.http.CacheControl;
import org.springframework.util.ClassUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.VersionResourceResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Serves the browser files of S2 libraries (s2-kit, s2-util) under a content-fingerprinted path so browsers can cache them for a year.
 * Registered automatically in Spring Boot (Spring MVC on the classpath); plain Spring MVC applications can {@code @Import} it.
 * <ul>
 * <li>{@code /s2-kit/<fingerprint>/**}: {@code public, max-age=31536000, immutable}. The fingerprint ({@link S2StaticResources}) changes
 * whenever a file changes, so a new release or a hot fix gets a new path after the application restarts.</li>
 * <li>{@code /s2-kit/**} (the old fixed path): still served with {@code no-cache}, so pages that have not switched keep working.
 * With Spring's resource URL encoding ({@code spring.web.resources.chain.enabled=true} in Spring Boot), Thymeleaf {@code @{/s2-kit/js/s2.util.js}}
 * is rewritten to the fingerprinted path.</li>
 * <li>An unknown fingerprint (for example an old page or another server during a rolling deploy) gets 404 with {@code no-store}:
 * it never serves different content under a fingerprint, which would be cached for a year.</li>
 * <li>Files from a directory (a local source build) or {@code spring.web.resources.chain.cache=false} (Spring Boot DevTools) are served
 * with {@code no-cache} instead, because they can change without a restart. {@code s2.kit.web.static.immutable} (true/false) overrides this decision.</li>
 * </ul>
 * Properties: {@code s2.kit.web.static.enabled} (default true), {@code s2.kit.web.static.libraries} (default {@code s2-kit,s2-util}),
 * {@code s2.kit.web.static.immutable} (default automatic).
 * <p>
 * Browser code should load every S2 module through one base path ({@link S2StaticResources#base(String)}, for example from a
 * {@code <meta>} tag). Mixing the old and the fingerprinted path on one page loads a module twice.
 * </p>
 *
 * <p><b>[한국어 설명]</b></p>
 * S2 라이브러리(s2-kit, s2-util)의 브라우저 파일을 내용 지문이 들어간 주소로 내보내 브라우저가 1년 동안 캐시하게 한다.
 * Spring Boot(Spring MVC 가 있을 때)에서는 자동으로 등록되고, 일반 Spring MVC 앱은 {@code @Import} 로 쓴다.
 * <ul>
 * <li>{@code /s2-kit/<지문>/**}: {@code public, max-age=31536000, immutable}. 지문({@link S2StaticResources})은 파일이 바뀌면 바뀌므로,
 * 새 릴리스나 급한 수정도 앱을 다시 시작하면 새 주소가 된다.</li>
 * <li>{@code /s2-kit/**}(예전 고정 주소): 그대로 {@code no-cache} 로 내보낸다 — 아직 바꾸지 않은 화면도 그대로 돈다.
 * Spring 의 자원 주소 바꾸기(Spring Boot 는 {@code spring.web.resources.chain.enabled=true})가 켜져 있으면 Thymeleaf {@code @{/s2-kit/js/s2.util.js}} 가
 * 지문 주소로 바뀐다.</li>
 * <li>모르는 지문(옛 화면, 차례로 배포하는 중의 다른 서버 등)은 404 + {@code no-store} — 지문 주소로 다른 내용을 내주면 1년 동안 캐시되므로 절대 내주지 않는다.</li>
 * <li>폴더에서 온 파일(로컬 소스 빌드)이나 {@code spring.web.resources.chain.cache=false}(Spring Boot DevTools)면 다시 시작하지 않아도 바뀔 수 있어
 * {@code no-cache} 로 내보낸다. {@code s2.kit.web.static.immutable}(true/false)을 주면 이 판단 대신 그 값을 쓴다.</li>
 * </ul>
 * 설정: {@code s2.kit.web.static.enabled}(기본 true), {@code s2.kit.web.static.libraries}(기본 {@code s2-kit,s2-util}),
 * {@code s2.kit.web.static.immutable}(기본 자동).
 * <p>
 * 브라우저 코드는 모든 S2 모듈을 기준 주소 하나({@link S2StaticResources#base(String)}, 예: {@code <meta>} 로 받은 값)로 불러야 한다.
 * 한 화면에서 예전 주소와 지문 주소를 섞으면 같은 모듈이 두 번 실행된다.
 * </p>
 *
 * @author devers2
 * @since 2.2.1
 */
@Configuration(proxyBeanMethods = false)
@Conditional(S2StaticResourcesConfiguration.OnServletWebMvc.class)
public class S2StaticResourcesConfiguration implements WebMvcConfigurer {

    /** Cache-Control of fingerprinted files | 지문 주소 파일의 Cache-Control */
    static final CacheControl IMMUTABLE = CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

    private final S2StaticResources resources;
    /** s2.kit.web.static.immutable — 없으면 null(자동) */
    private final Boolean forced;
    private final boolean devTools;

    public S2StaticResourcesConfiguration(Environment env) {
        String names = env.getProperty("s2.kit.web.static.libraries", "s2-kit,s2-util");
        this.resources = S2StaticResources.scan(ClassUtils.getDefaultClassLoader(), Arrays.asList(names.split(",")));
        this.forced = env.getProperty("s2.kit.web.static.immutable", Boolean.class);
        this.devTools = !env.getProperty("spring.web.resources.chain.cache", Boolean.class, true);
    }

    /**
     * The fingerprints, available to templates as {@code @s2Static}.
     *
     * <p><b>[한국어 설명]</b></p>
     * 지문 — 템플릿에서 {@code @s2Static} 으로 쓴다.
     *
     * @return fingerprints | 지문
     */
    @Bean
    public S2StaticResources s2Static() {
        return resources;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        for (String lib : resources.libraries()) {
            String location = "classpath:/META-INF/resources/" + lib + "/";
            String fp = resources.fingerprint(lib);
            boolean cache = forced != null ? forced : !devTools && resources.isFromJar(lib);
            // 지문 주소 — 지문이 맞을 때만 이 처리기로 온다(더 구체적인 패턴이 이김)
            registry.addResourceHandler("/" + lib + "/" + fp + "/**").addResourceLocations(location)
                    .setCacheControl(cache ? IMMUTABLE : CacheControl.noCache());
            // 예전 고정 주소 — 템플릿의 @{/s2-kit/...} 를 지문 주소로 바꿔 주는 것(VersionResourceResolver)도 이 처리기가 한다.
            // 모르는 지문(/s2-kit/<다른 값>/js/…)은 여기서 그 경로의 파일을 못 찾아 404 가 된다.
            registry.addResourceHandler("/" + lib + "/**").addResourceLocations(location)
                    .setCacheControl(CacheControl.noCache())
                    .resourceChain(true)
                    .addResolver(new VersionResourceResolver().addFixedVersionStrategy(fp, "/**"));
        }
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (resources.libraries().isEmpty()) {
            return;
        }
        // 파일을 찾으면 처리기가 Cache-Control 을 다시 쓴다. 못 찾은 404(모르는 지문 등)는 이 값 그대로 — 캐시에 남지 않게
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                response.setHeader("Cache-Control", "no-store");
                return true;
            }
        }).addPathPatterns(resources.libraries().stream().map(lib -> "/" + lib + "/**").toArray(String[]::new));
    }

    /**
     * Matches when Spring MVC and the Servlet API are on the classpath and {@code s2.kit.web.static.enabled} is not false.
     *
     * <p><b>[한국어 설명]</b></p>
     * Spring MVC·서블릿 API 가 있고 {@code s2.kit.web.static.enabled} 가 false 가 아닐 때.
     */
    static class OnServletWebMvc implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            ClassLoader cl = context.getClassLoader();
            return ClassUtils.isPresent("org.springframework.web.servlet.config.annotation.WebMvcConfigurer", cl)
                    && ClassUtils.isPresent("jakarta.servlet.http.HttpServletRequest", cl)
                    && context.getEnvironment().getProperty("s2.kit.web.static.enabled", Boolean.class, true);
        }
    }
}
