# s2-kit — 팀 공통 Java·웹 모듈

🌐 [English](README.md) | **한국어**

[![Java CI](https://github.com/devershq/s2-kit/actions/workflows/ci.yml/badge.svg)](https://github.com/devershq/s2-kit/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.devers2.internal/s2-kit?color=brightgreen&label=Maven%20Central)](https://central.sonatype.com/artifact/io.github.devers2.internal/s2-kit)
[![Java 17+](https://img.shields.io/badge/Java-17%2B-blue?logo=openjdk)](https://openjdk.org/)
[![License](https://img.shields.io/badge/License-Apache%202.0-orange.svg)](./LICENSE)

> [s2-util](https://github.com/devershq/s2-util)(`s2-core`) 위에 만든 **팀 공통 모듈**입니다. 파일, 페이징, Spring·서블릿 헬퍼, 프런트 JS/CSS를 모았습니다.
> PDF 스탬프·쪽 번호(`S2PdfUtil`)도 포함합니다. `s2-support`의 새 이름입니다.

---

## 📖 개요 (Overview)

`s2-kit`은 실용적인 Java/Spring 애플리케이션 개발에 맞춰 자주 사용하는 헬퍼 모듈과 반복적인 보일러플레이트를 모아둔 라이브러리입니다. 파일 관리, 페이징, Spring 컨텍스트 유틸리티, JSON/암호화/이미지 헬퍼 등을 포함합니다.

---

## 🧭 이 라이브러리에 대해

- **성격:** 개인·팀 프로젝트에서 함께 쓰려고 만든 공통 모듈입니다. 공개 저장소이고 Maven Central 에 있지만, 범용 라이브러리처럼
  모든 환경을 지원하는 것을 목표로 하지 않습니다. 그룹 ID 의 `internal`이 이 뜻입니다.
- **호환 정책:** 버전은 `주.부.수`를 따릅니다. 수 버전은 고침, 부 버전은 기능 추가이며 호환을 유지합니다. 호환이 깨지는 변경은 주
  버전에서만 하고, [CHANGELOG](./CHANGELOG.ko.md)에 ⚠️ 표시와 옮기는 방법을 적습니다.
- **기반:** `s2-core`(s2-util)를 함께 가져옵니다. `s2-core`의 변경은 [s2-util CHANGELOG](https://github.com/devershq/s2-util/blob/main/CHANGELOG.ko.md)를
  보십시오.
- **기능별로 더 필요한 것:**
  - PDF 스탬프·쪽 번호·병합(`S2PdfUtil`): Apache PDFBox(`org.apache.pdfbox:pdfbox`)를 추가합니다. 오피스·HTML 같은 문서를 PDF 로
    변환하는 기능은 이 라이브러리에 없습니다.
  - S3·S3 호환 저장소(`S2S3FileManagerImpl`): `software.amazon.awssdk:s3` 와 `software.amazon.awssdk:url-connection-client` 를
    추가합니다.
  - 선택 의존성(Spring, 서블릿, SFTP 등): 쓰는 기능만 추가합니다. 목록은 이 문서 맨 아래에 있습니다.
    Spring 은 6.0 이상이면 됩니다(6.0·6.2·7 에서 시험). 앱이 쓰는 버전을 그대로 쓰면 되고, 목록의 버전에 맞출 필요는 없습니다.
- **문의:** GitHub Issues 또는 [eseungsu.dev@gmail.com](mailto:eseungsu.dev@gmail.com).

### 🔀 s2-support 에서 옮기기

`s2-support` 1.x 를 쓰던 프로젝트는 다음을 바꾸면 됩니다. 옛 `s2-support` 1.x 는 Maven Central 에 그대로 남지만 더 고치지 않습니다.

| 항목 | 이전 (`s2-support` 1.x) | 지금 (`s2-kit` 1.0.0) |
| :--- | :--- | :--- |
| 좌표 | `io.github.devers2.internal:s2-support` | `io.github.devers2.internal:s2-kit` |
| 패키지 | `io.github.devers2.s2util.{support,file,pagination,spring,model}` | `io.github.devers2.s2kit.{...}` |
| 프런트 자원 | `/s2-util/js/s2.util.js`, `/s2-util/css/...` | `/s2-kit/js/s2.util.js`, `/s2-kit/css/...` |

- 그대로인 것: `s2-core` 패키지(`io.github.devers2.s2util.core`, `.json`, `.log` 등), 클래스 이름, JS 파일 이름과 API(`S2Util` 등),
  JSP 태그 URI, `s2.validator.js` 경로(`/s2-util/js/`, `s2-validator` 소속).
- 패키지와 경로는 한 번에 바꿀 수 있습니다:

```bash
grep -rlE 'devers2\.s2util\.(support|file|pagination|spring|model)\b|/s2-util/(js/s2\.(util|date|loading|dropzone)|css/)' src \
  | xargs sed -i -E 's/devers2\.s2util\.(support|file|pagination|spring|model)\b/devers2.s2kit.\1/g;
                     s#/s2-util/(js/s2\.(util|date|loading|dropzone)\.js|css/)#/s2-kit/\1#g'
```

- 1.1.5 이후의 다른 변경(⚠️ 호환성 포함)은 [CHANGELOG](./CHANGELOG.ko.md)를 확인하십시오.

---

## ✨ 주요 유틸리티

- **📁 파일 관리** — `FileManager`, `S2File`, `S2RemoteFile`을 통한 로컬 및 원격(SFTP/JSch, Spring) 파일 처리. `S2UploadQueue`는 대량·대용량
  업로드를 백그라운드에서 보내고, 실패하면 멈춘 곳부터 이어서 다시 시도
- **📄 페이징** — 목록/검색 UI를 위한 `S2PaginationInfo`, `S2PaginationTag`, `S2SearchVO`, 무한 스크롤용 키셋 페이지 처리(`S2Keyset`) 제공
- **🍃 Spring 유틸리티** — Spring 기반 앱을 위한 `S2ContextUtil`(AOP 조인포인트 파라미터), `S2AnnotationResolver`, `S2TransactionalFiles`(트랜잭션이 롤백되면 저장한 파일 삭제)
- **🔧 범용 헬퍼** — `S2RestApiUtil`(Spring 없이 REST 호출), `S2HashUtil`, `S2EncryptionUtil`, `S2ImageUtil`, `S2Canvas`, `S2HtmlSanitizer`, `S2WebPush`·`S2WebPushSender`, `S2Totp`, `S2RateLimiter`, `S2TypeUtil`, `S2CollectionUtil`, `S2StreamUtil`, `S2ServletUtil`, `S2QueryStringUtil`, `S2Uuid`
- **🗂️ 자료구조** — `S2LruMap` (`LinkedHashMap` 기반 LRU 캐시)
- **📑 PDF 후처리** — `S2PdfUtil`: 텍스트·쪽 번호·이미지·QR 스탬프, 워터마크, PDF·이미지 병합, 쪽 수 조회와 쪽 이미지 변환 (Apache PDFBox, 선택)
- **💬 사용자용 문구** — 사용자에게 보일 수 있는 실패는 메시지 키를 담아 요청 언어(영어·한국어)로 보여 줌
- **🌐 프런트엔드** — `s2.util.js`(fetch·템플릿·폼·대화상자), `s2.date.js`, `s2.editor.js`(Tiptap 서식 에디터), `s2.image.js`(사진 고르기·올리기 전 줄이기), `s2.push.js`·`s2.push.sw.js`(웹 푸시), `s2.pwa.js`(홈 화면에 추가), 로딩·드롭존 스크립트와 CSS (ES2020 모듈)

---

## 🚀 빠른 시작 가이드 (Quick Start)

### 1. 설치 (Installation)

`build.gradle` 또는 `pom.xml`에 다음 의존성을 추가합니다.

**[Gradle]**

```groovy
dependencies {
    implementation 'io.github.devers2.internal:s2-kit:1.4.0'
}
```

**[Maven]**

```xml
<dependency>
    <groupId>io.github.devers2.internal</groupId>
    <artifactId>s2-kit</artifactId>
    <version>1.4.0</version>
</dependency>
```

#### 선택적 확장 모듈 (`s2-validator`, `s2-validator-plugin`, `s2-jpa`)

> [!NOTE]
> `s2-kit`은 핵심 모듈인 **`s2-core`**를 `api` 전이 의존성으로 기본 포함하고 있으므로, 고성능 리플렉션, 지능형 캐시, 날짜/문자열 유틸리티 등은 별도 선언 없이 즉시 사용할 수 있습니다.

애플리케이션 요구사항에 따라 **[s2-util 제품군](https://github.com/devershq/s2-util)**의 동반 모듈을 선택적으로 추가하여 기능을 확장할 수 있습니다:

| 모듈 | 유형 및 좌표 | 주요 특징 및 기능 |
| :--- | :--- | :--- |
| **`s2-validator`** | 라이브러리<br>`io.github.devers2:s2-validator:2.3.0` | **서버/클라이언트 크로스 플랫폼 통합 검증**<br>• Java에서 작성한 검증 규칙을 클라이언트(JavaScript `s2.validator.js`)와 완벽 동기화.<br>• 30여 종 기본 규칙(이메일, 연락처, 날짜 등) 및 한국어 조사 자동 보정(`{0|은/는}`).<br>• Fluent 체이닝 API, 조건부 검증(`when`/`and`), 중첩/컬렉션 객체 검증 지원.<br>• `S2BindValidator`를 통한 Spring MVC `BindingResult` 완벽 연동. |
| **`s2-validator-plugin`** | Gradle 플러그인<br>`id 'io.github.devers2.validator' version '2.3.0'` | **빌드 시점 필드 유효성 검증** *(`s2-validator`의 동반 플러그인)*<br>• AST 기반 정적 코드 분석으로 빌드 시점(`compileJava`)에 대상 DTO의 필드 유효성 검사.<br>• `S2Validator.<DTO>builder().field("...")`에 지정된 필드가 실제 DTO 클래스에 존재하는지 대조 검증하여, 필드명 불일치나 리팩토링 누락을 빌드 단계에서 사전에 차단.<br>• 별도 설정 없는 Zero-Configuration 지원 (Gradle 전용). |
| **`s2-jpa`** | 라이브러리<br>`io.github.devers2:s2-jpa:2.3.0` | **JPA 동적 JPQL 쿼리 빌더**<br>• `S2Jpql` 및 `{{=key}}` 플레이스홀더를 활용한 템플릿 기반 동적 쿼리 생성.<br>• 조건부 파라미터 및 절 바인딩(`bindClause`, `bindParameter`, `bindOrderBy`).<br>• `LikeMode`(ANYWHERE, START, END)를 통한 안전한 LIKE 검색 및 인젝션 방지. |
| **`s2-util`** *(통합 번들)* | 라이브러리<br>`io.github.devers2:s2-util:2.3.0` | **s2-kit 과 함께 쓰지 마십시오.**<br>• 번들은 `s2-core` 클래스를 JAR 안에 담고 있어, `s2-kit`이 가져오는 `s2-core`와 같은 클래스가 클래스패스에 두 번 올라갑니다.<br>• `s2-kit`과 함께라면 위의 개별 모듈(`s2-validator`, `s2-jpa`)을 추가하십시오. |

**Gradle 설정 예시:**

```groovy
// build.gradle
plugins {
    id 'java'
    // [선택] S2Validator 빌드 시점 필드 정적 검증 플러그인 (Gradle 전용, 라이브러리와 별도 선언 필요)
    id 'io.github.devers2.validator' version '2.3.0'
}

dependencies {
    // 기본: s2-kit (s2-core 자동 포함)
    implementation 'io.github.devers2.internal:s2-kit:1.4.0'

    // [선택] PDF 스탬프·쪽 번호·병합 (S2PdfUtil)
    // implementation 'org.apache.pdfbox:pdfbox:3.0.8'

    // [선택] 요청 횟수 제한 (S2RateLimiter)
    // implementation 'com.bucket4j:bucket4j_jdk17-core:8.23.0'

    // [선택] 서버/클라이언트 통합 검증 기능이 필요한 경우
    implementation 'io.github.devers2:s2-validator:2.3.0'

    // [선택] 동적 JPQL 쿼리 작성이 필요한 경우
    implementation 'io.github.devers2:s2-jpa:2.3.0'

    // ⚠️ s2-util 통합 번들은 s2-core 를 안에 담고 있어 s2-kit 과 겹치므로 개별 모듈을 쓰십시오
}
```

**Maven 의존성 설정 예시:**

```xml
<!-- 기본: s2-kit (s2-core 자동 포함) -->
<dependency>
    <groupId>io.github.devers2.internal</groupId>
    <artifactId>s2-kit</artifactId>
    <version>1.4.0</version>
</dependency>


<!-- [선택] s2-validator -->
<dependency>
    <groupId>io.github.devers2</groupId>
    <artifactId>s2-validator</artifactId>
    <version>2.3.0</version>
</dependency>

<!-- [선택] s2-jpa -->
<dependency>
    <groupId>io.github.devers2</groupId>
    <artifactId>s2-jpa</artifactId>
    <version>2.3.0</version>
</dependency>
```

### 2. 주요 사용법 (Usage Examples)

#### 페이징 (`S2SearchVO`, `S2PaginationInfo`, `<s2:pagination>`)

```java
// S2SearchVO 는 요청의 pageNo, pageUnit, orderBy, searchKeyword ... 를 바인딩
List<Board> list = boardMapper.selectList(searchVO);   // LIMIT #{pageUnit} OFFSET #{firstIndex}
long total = boardMapper.selectCount(searchVO);
S2PaginationInfo<Board> page = new S2PaginationInfo<>(searchVO, list, total);

// 정렬 컬럼: 식별자만 남으며, ORDER BY ${column}에 쓸 때는 허용 컬럼을 지정
List<Map<String, String>> orderBy = searchVO.getOrderByList(List.of("REG_DT", "TITLE"));
```

```jsp
<%@ taglib prefix="s2" uri="http://ext.s2.kr/taglib/tags" %>
<s2:pagination paginationInfo="${page}" jsFunction="fn_list" jsParam="${boardType}" />
<%-- onclick="fn_list('notice', 2);" 로 렌더링되며 jsParam 은 이스케이프됨 --%>
```

#### 무한 스크롤용 키셋 페이지 처리 (`S2Keyset`, `S2KeysetPage`)

"N 쪽" 대신 "마지막으로 받은 행 다음부터" 불러온다 — 새 행이 생겨도 뒤쪽이 밀리지 않고(중복·건너뜀 없음) 뒤로 가도 느려지지 않는다.
마지막 키는 유일해야 한다(보통 id). 쪽 번호는 없으며, 바뀌는 점수로 정렬한 목록은 화면에서 이미 받은 id 를 다시 넣지 않는다.

```java
S2Keyset keyset = S2Keyset.of(S2Keyset.desc("b.reg_dt", Timestamp.class), S2Keyset.desc("b.id", Long.class));
S2Keyset.Condition after = keyset.after(cursor);   // 커서가 비면 첫 쪽
List<Object> params = new ArrayList<>(after.params());
params.add(size + 1);                              // 하나 더 받아 다음 쪽이 있는지 안다
List<Board> rows = jdbc.query("select ... from board b where b.deleted = false" + after.and()
        + " order by " + keyset.orderBy() + " limit ?", mapper, params.toArray());
S2KeysetPage<Board> page = S2KeysetPage.of(rows, size, b -> keyset.cursor(b.regDt(), b.id()));
// page.nextCursor() 를 "더 불러오기" 주소에 넣는다(마지막 쪽이면 null).
// 이전 항목: keyset.before(cursor) + keyset.reverseOrderBy() 로 받고 행을 뒤집는다.
```

#### 옆으로 밀어 다음·이전 항목 (`s2.swipe.js`)

요소가 손가락을 따라 움직이다 문턱을 넘으면 밀려 나간다. 세로 스크롤은 그대로. 화면 가장자리(시스템 뒤로 가기 손짓)·입력칸·카드 넘기기 영역에서
시작하거나 대화상자가 열려 있으면 받지 않는다. ES2020. `wheel: true` 면 트랙패드 두 손가락
가로 밀기도 받는다(그동안 브라우저 앞·뒤 이동 손짓은 막음). 마우스 끌기는 받지 않는다(글자 고르기) — 가로 휠이 없는 마우스는 키·버튼으로.

```js
import { S2Swipe } from '/s2-kit/js/s2.swipe.js';
S2Swipe.attach(document.querySelector('main'), {
  canSwipe: (dir) => Boolean(dir === 'next' ? nextUrl : prevUrl), // 갈 곳이 없으면 조금 밀렸다 돌아옴
  onSwipe: (dir) => { location.href = dir === 'next' ? nextUrl : prevUrl; },
  keys: true,                                                      // ← → 도
  wheel: true,                                                     // 트랙패드 가로 밀기
  peek: (dir) => document.querySelector(`[data-peek="${dir}"]`)    // 옆에서 따라 들어오는 미리 보기(선택)
});
```

`peek` 을 주면 끄는 동안 그 방향의 미리 보기가 요소 옆에 붙어 같이 들어온다(앱의 페이지 넘기기처럼). 미리 보기는 `position: fixed` 로,
평소에는 보이지 않게(`visibility: hidden`) 둔다. 보이는 동안 인라인 `visibility`·`transform` 과 자리를 잡을 `--s2-peek-top`·`--s2-peek-left`·`--s2-peek-width`
(요소 상자, px)를 받는다. 프레임마다 바뀌는 것은 `transform` 뿐이다.

#### 브라우저 파일을 1년 캐시 (`S2StaticResourcesConfiguration`, 지문 주소)

s2-kit·s2-util 의 브라우저 파일을 `/s2-kit/<지문>/js/s2.util.js` 처럼 **내용 지문이 들어간 주소**로도 내보내고 1년(`immutable`) 캐시한다.
지문은 앱이 시작할 때 파일 내용으로 계산하므로 라이브러리를 올리거나 고쳐도 주소를 손으로 바꿀 일이 없다 — 내용이 같으면 같은 주소, 바뀌면 새 주소.

- 예전 주소 `/s2-kit/js/...` 도 그대로 돈다(`no-cache` — 매번 바뀌었는지 묻는다).
- 모르는 지문(옛 화면, 차례로 배포하는 중의 다른 서버)은 404 + `no-store` — 다른 내용을 지문 주소로 내주지 않는다.
- 폴더에서 온 파일(로컬 소스 빌드)이나 Spring Boot DevTools(`spring.web.resources.chain.cache=false`)에서는 지문 주소도 `no-cache`.
- 설정: `s2.kit.web.static.enabled`(기본 true), `s2.kit.web.static.libraries`(기본 `s2-kit,s2-util`), `s2.kit.web.static.immutable`(true/false, 기본 자동).
- **한 화면에서 예전 주소와 지문 주소를 섞으면 같은 모듈이 두 번 실행된다** — 바꿀 때는 그 화면의 import 를 모두 바꾼다. 서비스 워커의 `importScripts` 는 예전 주소 그대로 둔다(주소가 바뀌면 다른 워커가 됨).

**적용 방법**

1. **Spring Boot + Spring MVC** — 의존성만 있으면 자동으로 켜진다. 템플릿 주소를 지문 주소로 바꾸는 필터(`ResourceUrlEncodingFilter`)는
   Boot 가 아래 설정이 있을 때 등록한다.

   ```yaml
   spring.web.resources.chain.enabled: true
   ```

2. **Spring MVC (Boot 없이)** — 설정을 가져오고 필터를 직접 등록한다. 주소는 `response.encodeURL` 을 거칠 때 바뀐다
   (Thymeleaf `@{...}`, JSP `<c:url>`·`<spring:url>`).

   ```java
   @Configuration
   @EnableWebMvc
   @Import(S2StaticResourcesConfiguration.class)
   class WebConfig { }
   // web.xml 이나 WebApplicationInitializer 에서 모든 주소(/*)에
   // org.springframework.web.servlet.resource.ResourceUrlEncodingFilter 를 등록한다
   ```

3. **Spring 없이** — 바뀌는 것이 없다. 예전처럼 `/s2-kit/js/...` 를 쓴다(서블릿 3.0 이상 컨테이너는 `WEB-INF/lib` 의 jar 안 `META-INF/resources` 를 그대로 내보냄).
   캐시 헤더는 컨테이너가 정한다(Tomcat 기본은 `Cache-Control` 없음 — 브라우저가 잠시 스스로 캐시할 수 있다). 배포 뒤 옛 파일이 남지 않게 하려면:

   ```java
   @WebFilter("/s2-kit/*")
   public class S2KitNoCacheFilter implements Filter {
       @Override
       public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain) throws IOException, ServletException {
           ((HttpServletResponse) res).setHeader("Cache-Control", "no-cache");
           chain.doFilter(req, res);
       }
   }
   ```

1·2 에서 화면은 기준 주소를 `<meta>` 로 넘기고, JS 는 그 값으로 모듈 주소를 만든다(JS 안에 쓴 주소는 필터가 바꾸지 못한다).
`<meta>` 가 없으면 예전 주소로 돌아가므로 3 에서도 같은 코드를 쓸 수 있다.

```html
<meta name="s2-kit" th:content="@{/s2-kit/js/s2.util.js}">   <!-- → /s2-kit/3f9a12c4d0/js/s2.util.js -->
<link rel="modulepreload" th:href="@{/s2-kit/js/s2.swipe.js}">
```

```js
const s2Url = (lib, path) => {
  const meta = document.querySelector(`meta[name="${lib}"]`);
  return new URL(`../${path}`, new URL(meta ? meta.content : `/${lib}/js/`, location.href)).href;
};
const { S2Util } = await import(s2Url('s2-kit', 'js/s2.util.js'));
```

#### 암호화·비밀번호 해시 (`S2EncryptionUtil`, `S2HashUtil`)

```java
// 여러 건(DB 컬럼, 목록 화면): 비밀 저장소에 둔 무작위 키, 빠름 (1건 1ms 미만)
SecretKey key = S2EncryptionUtil.keyFromBase64(System.getenv("APP_ENCRYPTION_KEY")); // generateKey()로 한 번 생성
String encrypted = S2EncryptionUtil.encrypt("010-1234-5678", key); // "s2k1:default:..." (AES-256-GCM)
String plain = S2EncryptionUtil.decrypt(encrypted, key);           // 틀린 키 → GeneralSecurityException

// 서비스 중단 없는 키 교체: 암호문에 키 이름이 기록됨
var keys = S2EncryptionUtil.KeyRing.builder()
        .add("default", key)                                        // 옛 키 (단일 키 API 는 "default"로 기록)
        .add("2027", newKey)
        .primary("2027")                                            // 새 값은 새 키로
        .build();
String value = keys.decrypt(encrypted);                             // 옛 암호문도 읽힘
String moved = keys.needsReencrypt(encrypted) ? keys.reencrypt(encrypted) : encrypted; // 천천히 옮김

// 사람이 입력한 비밀번호로 가끔: 일부러 느림 (PBKDF2, 1건 약 70ms)
String sealed = S2EncryptionUtil.encrypt("비밀 문자열", password);   // "s2v2:..."

String stored = S2HashUtil.hash(password);                          // PBKDF2, 반복 횟수 함께 저장
if (S2HashUtil.verify(input, stored) && S2HashUtil.needsRehash(stored)) {
    stored = S2HashUtil.hash(input);                                // 로그인 성공 시 1.x 해시 갱신
}
```

#### PDF 스탬프 · 쪽 번호 · 병합 (`S2PdfUtil`)

`S2PdfUtil`은 Apache PDFBox 만으로(외부 프로그램 없이) PDF 를 후처리하므로, 어떤 도구로 만든 PDF 에도 쓸 수 있습니다.
텍스트·쪽 번호·이미지·QR 스탬프, 워터마크, PDF·이미지 병합, 쪽 수 조회와 쪽 이미지 변환을 제공합니다. 오피스·HTML 같은 문서를
PDF 로 변환하지는 않습니다. 사용하려면 PDFBox 를 추가합니다.

```groovy
dependencies {
    implementation 'org.apache.pdfbox:pdfbox:3.0.8'
    // implementation 'com.twelvemonkeys.imageio:imageio-webp:3.15.2' // WebP 이미지를 넣을 때만
}
```

```java
var options = StampOptions.builder()
        .addText(Text.of("CONFIDENTIAL").position(Position.TOP_CENTER).pages(PageSelector.exceptFirst()))
        .addImage(ImageStamp.of(Path.of("seal.png")).topRight(25, 25).size(60, 60).pages(PageSelector.first()))
        .addQr(QrStamp.ofUrl("https://verify.example.com/doc/1").bottomRight(20, 20).size(75f).pages(PageSelector.last()))
        .pageNumber(PageNumber.of("%d / %d").position(Position.BOTTOM_CENTER))
        .build();
try (InputStream stamped = S2PdfUtil.stamp(Path.of("report.pdf"), options)) {
    stamped.transferTo(response.getOutputStream());
}

// PDF 를 순서대로 병합 (PDFBox 디스크 캐시로 큰 문서도 힙을 적게 씀)
try (InputStream merged = S2PdfUtil.mergePdfPaths(Path.of("cover.pdf"), Path.of("body.pdf"))) { ... }
```

- 한글은 한글 TrueType 폰트가 있어야 표시됩니다. `S2PdfUtil.setDefaultFont(Path)`로 지정하거나, 서버에 설치된 폰트를 자동으로
  찾습니다(`SYSTEM_FONT_CANDIDATES`). 폰트가 없으면 `#`으로 깨지는 대신 안내 예외가 납니다.
- 결과는 `S2ResourceInputStream`이며, 닫으면 임시 파일이 지워집니다.

#### SFTP (`S2SftpFileManagerImpl`)

```java
// 서버 호스트 키를 known_hosts 로 검증 (null 이면 ~/.ssh/known_hosts)
FileManager sftp = new S2SftpFileManagerImpl("sftp.example.com", 22, "app", "/keys/id_ed25519", null, null,
        null, null, null, "/etc/ssh/known_hosts_sftp", false);
sftp.writeFile(inputStream, "/upload/2026", "report.pdf");          // 이름에 "../x" 는 거부됨
```

- 기본값은 일반 파일 서버(4 vCPU / 8GB / 1Gbps, 앱 서버 2대, OpenSSH 기본 설정) 기준입니다. 연결은 최대 64개, 만든 직후 8개를
  미리 열고, 신규 연결은 동시에 4개까지만 맺으므로 `sshd_config`를 바꾸지 않아도 됩니다. 값은 모두 바꿀 수 있습니다(생성자 인자,
  Spring `sftp.*` 설정). 연결마다 SFTP 채널을 한 번에 하나만 열어 `MaxSessions`는 늘릴 필요가 없습니다.
- 풀이 가득 차면 호출 측은 기다렸다가 실패하며, 최대치보다 많은 연결을 열지 않습니다.
- 증상별로 무엇을 조절할지, 규모별 출발점, `sshd_config`와 Spring 설정: **[SFTP-GUIDE.ko.md](./SFTP-GUIDE.ko.md)**.

#### S3·S3 호환 저장소 (`S2S3FileManagerImpl`)

```java
// AWS S3, Oracle Cloud Object Storage, Cloudflare R2, MinIO … 모두 같은 코드 — 설정만 다름
FileManager s3 = new S2S3FileManagerImpl(S2S3Options.builder()
        .endpoint("https://<계정>.r2.cloudflarestorage.com")       // AWS S3 면 생략
        .region("auto").bucket("uploads").credentials(accessKey, secretKey)
        .pathStyle(false)                                         // MinIO·Oracle Cloud 는 true
        .build());
s3.writeFile(inputStream, "img/2026/11", "photo.jpg");             // 키: img/2026/11/photo.jpg ("../x" 는 거부됨)
```

- `software.amazon.awssdk:s3` 와 `software.amazon.awssdk:url-connection-client` 를 추가합니다(선택 의존성). SDK 기본 HTTP
  클라이언트가 함께 있어도 가벼운 JDK HTTP 클라이언트를 씁니다 — 기본 클라이언트(`software.amazon.awssdk:s3` 의 `apache-client`·
  `apache5-client`·`netty-nio-client`)를 빼면 애플리케이션이 작아집니다.
- 로컬·SFTP 와 같은 규칙: `overwrite` 가 아니면 있는 객체를 바꾸지 않습니다 — 조건부 쓰기(`If-None-Match: *`)라 이를 지원하는
  저장소(AWS S3, R2 등)에서는 같은 이름을 동시에 써도 하나만 성공합니다. 지원하지 않는 저장소에서는 "확인 후 쓰기"로 바뀝니다
  (원자적이지 않음, 한 번 기록).
- 버킷이 최상위라 `savePath` 는 상대 폴더입니다. `keyPrefix` 로 모든 객체를 한 폴더 아래에 둘 수 있습니다.
- 체크섬은 저장소가 요구할 때만 보냅니다(SDK 2.30 부터 기본으로 붙는 새 체크섬을 일부 S3 호환 저장소가 거절). 키를 주지 않으면
  SDK 기본 인증(환경 변수·인스턴스 역할)을 씁니다.
- 시간 제한: `connectTimeout`(기본 2초)·`readTimeout`(30초)·`maxAttempts`(3번). 연결은 받으면서 답이 없는 저장소는 호출을
  `readTimeout` × `maxAttempts` 쯤 붙들므로, 화면을 기다리는 사람이 있는 곳에서는 줄입니다(예: 5초·2번). 올리기에는 크기만큼(초당 128KB) 더 줍니다.
- 없는 파일은 `S2FileNotFoundException`(로컬·SFTP 도 같음), 저장소를 쓸 수 없으면 그 밖의 `S2RuntimeException` 입니다.
- 쉬는 연결을 주소마다 50개까지 다시 씁니다. JDK 는 5개만 남기고 JVM 전체 설정(`http.maxConnections`)뿐이라, 앱이 정해 두지 않았을 때만 정합니다.
- 다 쓰면 `close()` 를 부릅니다.

#### 업로드 큐 (`S2UploadQueue`)

요청이 몰리거나 대량·큰 파일을 올릴 때 씁니다. 요청 스레드는 파일을 임시 파일로 받기만 하고, 정해진 수의 백그라운드 전송이
보내므로 웹 요청 스레드도 파일 서버도 과부하되지 않습니다.

```java
// 애플리케이션마다 하나, 종료 때 닫기 (Spring: @Bean(destroyMethod = "close"))
S2UploadQueue queue = S2UploadQueue.builder(fileManager)
        .concurrency(8)            // 동시 전송 수 = 쓰는 연결 수
        .maxQueued(1000)           // 넘으면 바로 거절 (S2UploadRejectedException)
        .maxFileBytes(500L << 20)  // 선택: 크기 제한
        .build();

queue.submit(multipartFile.getInputStream(), "/upload/2026", storedName)
     .whenComplete((size, error) -> repository.markUploaded(id, error == null));
```

- 일시적 실패는 다시 시도하며(3번, 2초 → 4초, 무작위로 흩뜨림) SFTP 에서는 멈춘 곳부터 이어 보냅니다. 같은 이름의
  파일(`S2FileExistsException`)이나 잘못된 경로는 다시 시도하지 않습니다. 임시 폴더 디스크 여유가 1GB 미만이면 업로드를
  거절합니다(`minFreeDiskBytes`).
- 대용량 업로드(Spring·nginx 설정, 큐 크기 정하기): [SFTP-GUIDE.ko.md 8절](./SFTP-GUIDE.ko.md#8-대용량-업로드-수백-mb).
- 큐는 메모리에만 있어 종료 때 끝나지 않은 업로드는 사라집니다. 결과를 (상태 컬럼 등에) 기록하십시오.

#### 트랜잭션을 따라가는 파일 (`S2TransactionalFiles`)

Spring 트랜잭션 안에서 파일을 저장하고, 롤백되면 지웁니다. 실패한 업로드가 DB 에 기록이 없는 파일을 남기지 않습니다. 모든
`FileManager`(로컬·SFTP·S3)에 쓸 수 있습니다.

```java
@Transactional(rollbackFor = Exception.class) // 기본 설정은 IOException 같은 체크 예외에 커밋함
public void upload(List<MultipartFile> uploads) throws IOException {
    for (MultipartFile upload : uploads) {
        String storedName = S2Uuid.generateUuidV7().toString();
        S2TransactionalFiles.writeFile(fileManager, upload.getInputStream(), "/upload/2027", storedName);
        fileMapper.insert(storedName, upload.getOriginalFilename());
    }
}
```

- 새 파일만 씁니다. 이미 있는 파일은 거절하고(`S2FileExistsException`) 건드리지 않습니다. 파일마다 UUID 같은 다른 이름을 주십시오.
- 호출한 스레드에 트랜잭션이 없으면 아무것도 쓰지 않고 `IllegalStateException` 을 던집니다. `@Async` 메서드와 `S2UploadQueue` 는
  다른 스레드에서 돕니다.
- 커밋됐는지 알 수 없으면(연결이 끊김) 파일을 지우지 않고 경로를 로그에 남깁니다. 지우지 못한 파일도 로그에 남깁니다.
- 파일을 보내는 동안 DB 연결을 붙듭니다. 큰 파일은 `S2UploadQueue` 로 보내십시오.
- 그래도 파일이 남을 수 있는 때: 프로세스가 강제로 끝났을 때, 쓰는 도중에 저장소 연결이 끊겼을 때, 저장점(`Propagation.NESTED`)까지만
  롤백됐을 때.

#### 사용자에게 보여 줄 문구 (`S2Localizable`)

예외 메시지는 로그용으로 영어입니다. 사용자에게 보일 수 있는 실패(이미 있는 파일, 가득 찬 업로드 큐, 너무 큰 파일, 읽을 수 없는
이미지, 암호가 걸린 PDF 등)는 메시지 키를 함께 담고, **요청한 사용자**의 언어로 문구를 만듭니다(한국어·영어 포함, s2-util
`S2Localizable`).

```java
@ExceptionHandler(Exception.class)
ResponseEntity<String> handle(Exception e, Locale locale) {
    return ResponseEntity.badRequest()
            .body(S2Localizable.localizedMessageOrDefault(e, locale)); // 키가 없으면 일반 문구
}
```

- 키와 문구: `io/github/devers2/s2kit/messages(_ko).properties`(`S2KitMessages`). 문구를 바꾸려면 앱 번들
  (`S2ResourceBundle.setDefaultBasename`)에 같은 `s2kit.*` 키를 둡니다. 사용자 문구에는 서버 경로를 넣지 않습니다.

#### AOP 파라미터 (`S2ContextUtil`)

```java
@Before("@annotation(audited)")
public void audit(JoinPoint joinPoint, Audited audited) {
    // userId 라는 파라미터, 또는 VO/Map 인자의 userId 필드
    Object userId = S2ContextUtil.getJoinPointParameter(joinPoint, "userId");
}
```

#### REST 호출 (`S2RestApiUtil`)

JDK `HttpClient` 를 쓰고 Spring 타입을 쓰지 않으므로, Spring 버전과 상관없이(Spring 이 없어도) 똑같이 동작합니다.

```java
S2RestApiUtil.Response response = S2RestApiUtil.post("https://api.example.com/users")
        .bearer(token)
        .json(Map.of("name", "Kim"))            // 또는 form(이름, 값), file(이름, 경로), body(바이트, 형식)
        .timeout(Duration.ofSeconds(5))         // 본문을 다 받을 때까지 전체 시간 (기본 30초)
        .send();
if (response.isSuccess()) {                     // 4xx·5xx 는 예외가 아니라 응답으로 돌려줌
    UserDto user = S2JsonUtil.fromJson(response.text(), UserDto.class);
}

// 경로에 넣는 값은 encode 로 감쌉니다
S2RestApiUtil.delete("https://api.example.com/users/" + S2RestApiUtil.encode(email)).bearer(token).send();
```

- `send()` 는 응답을 끝까지 받지 못했을 때만 `IOException` 을 던집니다(연결 실패, 시간 초과, 본문이 `maxResponseBytes`(기본 10MB)를 넘음).
- 리다이렉트는 따라가지 않고 3xx 를 그대로 돌려줍니다. 로그에는 호스트만 남기고 경로·쿼리·헤더 값은 남기지 않습니다.
- JVM 을 끄지 않고 웹 앱만 재배포하면(톰캣의 WAR), 앱이 멈출 때(`@PreDestroy`·`contextDestroyed`) `S2RestApiUtil.shutdown()` 을 부르십시오.
  클라이언트 스레드가 바로 끝나 옛 앱이 메모리에 남지 않습니다. SFTP 를 쓰면 s2-core 의 `S2ThreadUtil.shutdownCommonExecutor()` 도 함께 부르십시오(전송 정리에 공용 실행기를 씀).

#### JSON 헬퍼 (`S2JsonUtil`, s2-core)

`S2JsonUtil`은 `s2-core` 2.0.0 부터 `s2-core`(`io.github.devers2.s2util.json.S2JsonUtil`)에 있습니다. `s2-kit`이 `s2-core`를 함께
가져오므로 별도 의존성은 필요 없습니다. 자세한 내용은 s2-util MANUAL 의 "경량 JSON" 절을 참고하십시오.

```java
import io.github.devers2.s2util.json.S2JsonUtil;

String json = S2JsonUtil.toJson(myObject);
MyDto dto = S2JsonUtil.fromJson(json, MyDto.class);   // 실패 시 S2JsonException (null 을 돌려주지 않음)
```

#### 겹침 순서 (`s2.util.css`, `s2.loading.css`)

모달 3000 < 로딩 2147482000 < 알림·확인 창 2147483000 < 토스트 2147483100(브라우저 최대값은 2147483647). 바꾸려면 화면의 CSS 에서 변수만 정한다(필요한 것만).

```css
:root {
  --s2-z-modal: 3000;
  --s2-z-loading: 2147482000;
  --s2-z-dialog: 2147483000;
  --s2-z-toast: 2147483100;
}
```

모달만 낮은 것은 모달 안에서 연 달력·선택 목록(`body` 에 붙고 보통 3001~99999)이 모달 위에 보이게 하기 위해서다. 다른 요소에 가려지는 모달 하나만 올리려면 `S2Util.showModal(content, { zIndex: 50000 })`.

`<dialog>` 를 `showModal()` 로 열면 브라우저의 맨 위 층에 떠서 어떤 z-index 로도 넘지 못한다. 그래서 로딩, 알림·확인 창, 토스트는 열린 dialog 안에 넣어 보여 주고, dialog 가 닫히면 `body` 로 옮긴다.

#### 서식 에디터 (`s2.editor.js`, `S2HtmlSanitizer`)

`s2.editor.js` 는 [Tiptap](https://tiptap.dev)(MIT 확장만, `vendor/tiptap.bundle.js` 로 묶음, gzip 약 130KB)을 감쌉니다.
묶음은 `S2Editor.create` 를 처음 부를 때 불러오므로 에디터가 없는 화면은 받지 않습니다. 도구 막대(굵게·기울임·밑줄·소제목 2단계·목록·인용·링크·사진·되돌리기),
폼 입력칸과 HTML 동기화, 글자 수 세기, 붙여넣기·끌어 놓기·고른 사진을 콜백으로 올리는 기능을 붙입니다.

```html
<link rel="stylesheet" href="/s2-kit/css/s2.editor.css">
<div id="body-editor"></div>
<textarea id="body" name="body" hidden></textarea> <span id="body-count"></span>
<script type="module">
  import { S2Editor } from '/s2-kit/js/s2.editor.js';
  const editor = await S2Editor.create({
    element: '#body-editor', input: '#body', counter: '#body-count', maxLength: 5000,
    placeholder: '내용을 적어 주세요',
    labels: { bold: '굵게' },                         // 버튼 이름(기본은 한국어)
    uploadImage: async (file) => (await upload(file)).url   // 있으면 사진 버튼·붙여넣기·끌어 놓기가 켜짐
  });
</script>
```

`maxLength` 를 넘는 글도 에디터가 자르거나 막지 않습니다. 붙여 넣은 글이나 상한을 낮추기 전에 쓴 글을 잃지 않게, 글자 수 표시에 `s2-editor-over` 클래스(기본 빨강)만
붙이고 줄이는 것은 쓰는 사람에게 맡깁니다. 보낸 글은 서버에서 `S2HtmlSanitizer.countCharacters` 로 확인해 거절합니다(화면에 보인 수와 같음).

브라우저 검사는 우회할 수 있으므로 서버에서 HTML 을 반드시 다시 정리합니다. `S2HtmlSanitizer`(jsoup)는 에디터가 만드는 태그만 남기고,
링크는 `http`/`https`/`mailto` 만 `rel="nofollow noopener ugc"` 를 붙여 허용하며, 사진은 지정한 주소 접두어로 시작할 때만 남깁니다.
`S2ImageUtil.reencodeToFit` 은 올린 사진을 다시 저장해(GPS 위치 같은 EXIF 정보 제거) 크기 상한에 맞춥니다.
브라우저에서 이미 줄여 올리는 사진(`s2.image.js` 의 `S2Image.shrink`)에는 `sanitizeToFit` 을 쓰면, 이미 작고 바로 선 JPEG·PNG 는
다시 압축하지 않고 메타데이터만 떼어 냅니다(무손실). 다시 저장해야 할 때는 투명한 부분이 없으면 JPEG 로 저장합니다.
썸네일을 요청 밖(대기열 등)에서 만든다면 `stripMetadata` 로 메타데이터만 떼어 바로 저장할 수 있습니다. 그림을 풀지 않으므로 1밀리초 안팎이면 끝나고,
떼는 것만으로 안 되는 사진(돌려야 함, JPEG·PNG 가 아님, 구조가 다름)이면 `null` 을 돌려줍니다.

```java
private static final S2HtmlSanitizer SANITIZER = S2HtmlSanitizer.editor("/files/");

String safe = SANITIZER.sanitize(request.body());
String text = SANITIZER.toPlainText(safe);                    // 검색·미리보기용
int length = SANITIZER.countCharacters(safe);                 // 에디터가 보여 준 글자 수 — maxLength 확인용
byte[] image = S2ImageUtil.reencodeToFit(uploaded, 2048, 2048);
byte[] photo = S2ImageUtil.sanitizeToFit(uploaded, 2048, 2048, 2 * 1024 * 1024);  // 브라우저에서 줄인 사진 — 2MB 안이면 두 번 압축하지 않음
Map<Integer, byte[]> sizes = S2ImageUtil.sanitizeToFit(uploaded, List.of(2048, 1440, 640), 2 * 1024 * 1024);  // 썸네일까지 여러 크기 — 사진은 한 번만 풂
byte[] clean = S2ImageUtil.stripMetadata(uploaded);           // 풀지 않고 메타데이터만 뗌 — null 이면 sanitizeToFit 으로
```

묶음은 `tools/editor-bundle/build.sh` 로 다시 만듭니다(정확한 버전은 그 폴더의 `package.json`). 스크립트가 ES2021 이후 호출 몇 개를 ES2020 으로 바꾸고
(`src/test/js/es-after-2020.mjs` 의 ES2021 이후 문법·API 가 남으면 실패), 묶음에 든 패키지 전체의 라이선스 원문을 묶음 옆에 쓰고, 지원 브라우저 하한인 Chromium 80 에서
에디터를 실제로 돌려 봅니다(`tools/editor-bundle/legacy-chrome.sh` 로 한 번 받아 둠, 따로 돌리려면 `node tools/editor-bundle/verify-legacy.mjs`). Tiptap 을 올릴 때는
`tools/editor-bundle/update.sh <버전|latest>` 를 돌리고 [tools/editor-bundle/README.ko.md](tools/editor-bundle/README.ko.md) 를 따릅니다.

#### 서버가 그리는 이미지 (`S2Canvas`)

링크 미리보기 카드(`og:image`)처럼 서버가 그리는 이미지용입니다. 바탕, 꽉 채운 사진, 둥근 상자, 낱말 단위로 줄을 바꾸고(CSS `word-break: keep-all` 처럼
한국어 낱말을 쪼개지 않음) 넘치면 말줄임표를 붙이는 글자, PNG 저장을 제공합니다. 서버 글꼴에 기대지 않고 애플리케이션에 함께 둔 글꼴 파일을 한 번 읽어 씁니다.

```java
private static final Font BLACK = S2Canvas.loadFont(Card.class.getResourceAsStream("/fonts/Pretendard-Black.ttf"));

S2Canvas canvas = S2Canvas.create(1200, 630, Color.WHITE)
        .drawCover(coverBytes, 0, 0, 1200, 630)
        .fill(new Color(255, 255, 255, 224));                 // 사진 위 흰 막
Font title = BLACK.deriveFont(76f);
canvas.drawLines(canvas.wrap(text, title, 1056, 2), title, Color.DARK_GRAY, 72, 140, 1.2f);
canvas.roundRect(72, 520, 240, 60, 30, Color.BLACK, null, 0);  // 알약 모양
byte[] png = canvas.toPng();
```

#### 웹 푸시 (`S2WebPush`, `S2WebPushSender`, `s2.push.js`, `s2.push.sw.js`)

보내는 데 계정·외부 라이브러리가 필요 없습니다 — JDK 로 내용을 암호화(RFC 8291 `aes128gcm`)하고 VAPID 헤더(RFC 8292)에 서명합니다.
키 쌍은 한 번 만들어(`S2WebPush.generateKeys()`) 계속 쓰고, 화면은 그 공개 키로 `S2Push.subscribe` 해 구독하며, 서비스 워커는
`s2.push.sw.js` 를 불러 아래 JSON 을 알림으로 띄웁니다.

```java
S2WebPushSender sender = new S2WebPushSender(publicKey, privateKey, "mailto:admin@example.com"); // 스레드 안전 — 하나를 나눠 쓰고 앱이 멈출 때 close()
byte[] json = "{\"title\":\"끝났어요\",\"body\":\"…\",\"url\":\"/items/1\"}".getBytes(UTF_8);
switch (sender.send(endpoint, p256dh, auth, json, Duration.ofHours(24))) {
    case SENT -> { }
    case GONE -> repository.delete(subscription);   // 404·410: 구독이 사라짐
    case FAILED -> { }                             // 나중에 다시
}
```

구독 주소는 화면이 보내온 값이므로, 이렇게 만든 발송기는 알려진 브라우저 푸시 서비스(구글·모질라·마이크로소프트·애플)로만 보내고 그 밖은 `FAILED` 입니다.
구독을 저장할 때도 `S2WebPushSender.isKnownPushService(endpoint)` 로 확인하세요. `HttpClient` 를 직접 넘겨 만든 발송기는 검사하지 않으므로 반드시 확인합니다.

화면에서 켤 때는 `S2Push.ensure` 가 권한 창 → 구독 → 서버 저장 → 결과 상태를 한 번에 처리합니다. 버튼 클릭 처리 안에서 부르고, 결과가 `'on'` 일 때만 켭니다.
사용자가 한 번 막으면(`'denied'`) 사이트는 다시 물을 수 없습니다 — 브라우저가 창 없이 곧바로 거절하므로 브라우저의 사이트 설정(주소창 자물쇠 → 알림 허용,
아이폰 홈 화면 앱은 설정 → 알림)에서 바꾸도록 안내합니다.

```js
const result = await S2Push.ensure('/sw.js', vapidPublicKey, {
  onSubscribe: (subscription) => fetch('/api/push/subscription', { method: 'POST', body: JSON.stringify(subscription), … })
});
if (result === 'on') turnOn();                         // 'prompt'(창을 그냥 닫음)면 그대로
else if (result !== 'prompt') showHowToAllow(result);  // 'denied'·'needs-install'(아이폰 홈 화면에 추가)·'unsupported'
```

---

## ⚙️ 요구사항 (Requirements)

본 프로젝트는 **JDK 21** 환경에서 빌드되었으나, **Java 17 이상**의 모든 환경에서 안정적으로 사용할 수 있습니다.

프런트 스크립트(`/s2-kit/js/*.js`)는 **ES2020** 으로 작성한 ES 모듈이므로 `<script type="module">`(또는 `import`)로 불러옵니다.
지원 브라우저: Chrome·Edge 80 이상, Firefox 74 이상, Safari 13.1 이상(iOS 13.4 이상). Internet Explorer 는 지원하지 않습니다.
하한보다 구형이면 문법을 읽지 못해 스크립트가 실행되지 않습니다. 웹 푸시는 iOS 16.4 이상(홈 화면에 추가한 앱)에서 됩니다.
`./gradlew check` 때 `node --test`(`src/test/js`)로 함께 확인합니다.

---

## 📜 라이선스 및 저작권 (License & Copyright)

본 라이브러리는 **Apache License 2.0** 하에 제공됩니다. 사용자는 라이선스의 의무 사항(저작권 고지, 소스 코드 공개 범위 등)을 준수하는 조건 하에 자유롭게 사용, 수정 및 재배포가 가능합니다. 상세한 조건은 **[LICENSE](./LICENSE)** 파일을 반드시 확인해 주세요.

- **저작권 2020 - 2027 devers2 (이승수, 대한민국 대전)**
- 문의: [eseungsu.dev@gmail.com](mailto:eseungsu.dev@gmail.com)

**제3자 라이브러리 고지:** 본 프로젝트는 외부 라이브러리를 사용합니다. 상세한 제3자 라이브러리 고지사항은 **[licenses/NOTICE](./licenses/NOTICE)** 파일을 참조해 주세요.

---

s2-kit Version: 1.4.0 (2026-12-26)

[//]: # 'S2_DEPS_INFO_START'

---

**특정 기능(예: S2BindValidator)을 사용하려면 런타임에 다음 의존성을 엔드유저 프로젝트에 명시적으로 추가해야 합니다.** 이 의존성이 누락되면 런타임에 `java.lang.NoClassDefFoundError`가 발생합니다.

**[Gradle 사용자]**

```groovy
dependencies {
    // 선택적 기능을 위한 필수 런타임 의존성
    implementation 'com.google.code.findbugs:jsr305:3.0.2'
    implementation 'org.springframework:spring-context:6.2.19'
    implementation 'org.springframework:spring-tx:6.2.19'
    implementation 'org.springframework:spring-web:6.2.19'
    implementation 'org.springframework:spring-webmvc:6.2.19'
    implementation 'org.springframework.integration:spring-integration-sftp:6.5.10'
    implementation 'jakarta.servlet:jakarta.servlet-api:6.1.0'
    implementation 'jakarta.servlet.jsp:jakarta.servlet.jsp-api:4.0.0'
    implementation 'org.aspectj:aspectjweaver:1.9.27'
    implementation 'org.apache.pdfbox:pdfbox:3.0.8'
    implementation 'com.bucket4j:bucket4j_jdk17-core:8.23.0'
    implementation 'software.amazon.awssdk:s3:2.60.4'
    implementation 'software.amazon.awssdk:url-connection-client:2.60.4'
}
```

[//]: # 'S2_DEPS_INFO_END'

#### 요청 횟수 제한 (`S2RateLimiter`)

키(회원 번호·클라이언트 IP·이메일 주소 등)마다 토큰 버킷으로 요청 수를 제한한다(Bucket4j). 요청마다 잠금이 없고, 메모리는 일정 이상 늘지 않는다(쓰지 않는 키는 지우고,
서로 다른 키가 몰려도 `maxKeys` 아래). 횟수는 서버마다 따로 세므로 남용을 거르는 데 쓰고, 서버를 가로질러 정확해야 하는 제한은 공유 저장소에서 센다.
`com.bucket4j:bucket4j_jdk17-core` 를 추가해야 쓸 수 있다.

```java
S2RateLimiter pages = S2RateLimiter.builder()
        .limit(40, Duration.ofSeconds(10))   // 순간 몰림
        .limit(120, Duration.ofMinutes(1))   // 평균
        .build();
S2RateLimiter.Result result = pages.tryAcquire(clientIp);
if (!result.allowed()) {
    response.setHeader("Retry-After", String.valueOf(result.retryAfterSeconds()));
    response.sendError(429);
}
```

#### 2단계 인증 (`S2Totp`)

모든 인증 앱이 지원하는 TOTP(RFC 6238, HMAC-SHA1·30초·6자리) 코드. 비밀값을 만들어 QR 을 보여 주고, 첫 코드를 확인한 뒤 비밀값을 암호화해 저장한다.

```java
String secret = S2Totp.newSecret();
String svg = S2Totp.qrSvg(S2Totp.uri("내 서비스", "admin", secret), 200); // 서버에서 그림
long step = S2Totp.verify(secret, typedCode, Instant.now().getEpochSecond()); // -1 이면 틀림
// step 을 저장해 두고 그보다 크지 않은 칸의 코드는 거절(재사용 방지)
```
