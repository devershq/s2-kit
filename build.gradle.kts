/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2027 devers2 (이승수, Daejeon, Korea)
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

/*
 * [Version Catalog]
 * 의존성 및 플러그인 버전은 'gradle/libs.versions.toml' 파일에서 통합 관리
 * 별도 설정 없이 Gradle이 기본 경로(gradle/libs.versions.toml)를 자동으로 인식하여 'libs' 접근자로 제공
 */
plugins {
    `java-library`
    `maven-publish`
    signing
    alias(libs.plugins.s2.build.support)

    /*
     * ⭐ [Shadow / Relocation 스위치 — 이 alias와 아래의 shadedPackagePrefix는 반드시 함께 켜고 꺼야 한다]
     * 이 alias만 단독으로 켜면 S2BuildUtils는 이를 사용하지 않는다 (shadowJar 태스크는 등록되지만
     * assemble/publish 파이프라인과 무관하게 방치됨). shadedPackagePrefix까지 함께 설정해야만
     * S2BuildUtils가 shadowJar를 실제 패키징에 편입시킨다.
     *
     * - 둘 다 꺼짐(기본값, 지금 상태): 배포 시 Standard JAR(의존성 미포함, POM으로 전이),
     *   로컬 빌드 시 Fat JAR(runtimeClasspath 전체 병합, relocation 없음) — Shadow 플러그인 미관여.
     * - 둘 다 켜짐: 배포 시 Shaded JAR(implementation/runtimeOnly는 relocate되어 JAR에 포함,
     *   api는 JAR에서 빠지고 POM에만 compile scope로 추가됨),
     *   로컬 빌드 시 Relocated Fat JAR(api 포함 전체를 담되 api를 제외한 나머지만 relocate) — shadowJar 사용.
     *
     * 자세한 4가지 조합 표는 S2BuildUtils 클래스 최상단 Javadoc(Packaging Strategies) 참고.
     */
    // alias(libs.plugins.shadow)
}

import io.github.devers2.buildsupport.S2BuildUtils

/*
 * Maven 좌표 설정
 * - group: 프로젝트의 그룹 ID (예: io.github.devers2, com.example)
 * - version: 프로젝트 버전
 *
 * ❗중요: 동일한 소스를 다른 조직/목적으로 배포하는 경우 group을 다르게 설정해야 한다.
 *   예시) 원본: io.github.devers2, 포크: com.company
 *   이렇게 하면 의존성 관리 도구가 서로 다른 아티팩트로 인식하여 같은 리포지토리라도 별도 아티팩트로 취급된다.
 *
 * 💡 [문서 버전 자동 동기화 안내]
 * Gradle 빌드 또는 태스크 실행 시, 아래 version에 지정된 값으로
 * S2BuildUtils.updateReadmeWithVersionAndDependencies()에 설정된 대상 파일들
 * (README.md, README.ko.md 등)의 의존성 코드 블록(Gradle/Maven) 및 인라인 버전이
 * 현재 version 값으로 자동 동기화됩니다.
 * 하단 버전 고지(Version: x.x.x)의 경우, 기존 문서의 버전과 다를 때(버전 변경 시)
 * 새 버전 번호와 실행 당일의 릴리즈 날짜(YYYY-MM-DD)로 함께 자동 갱신됩니다.
 * -SNAPSHOT 버전은 적지 않고 기존 번호를 둡니다.
 */
group = "io.github.devers2.internal"
version = "1.5.0-SNAPSHOT"

// 원격 저장소에 스냅샷(-SNAPSHOT)은 develop 에서만, 정식 번호는 커밋을 마친 main 에서만 올린다 — 어긋나면 S2BuildUtils 가 배포를 막는다
extra["snapshotBranch"] = "develop"
extra["releaseBranch"] = "main"

// Shadow Plugin - Relocation 패키지 설정
// ⚠️ 이 값을 설정해도 위 plugins{} 블록의 shadow alias가 함께 켜져 있지 않으면 아무 효과가 없다 (둘 다 켜야 함).
// extra["shadedPackagePrefix"] = "io.github.devers2.s2kit.shaded"

// ========================================================================
// ⭐ [사용자 설정 (User Configuration)]
// 개발자가 프로젝트 상황에 맞춰 자주 변경하거나 확인해야 하는 설정
// ========================================================================

/**
 * 기본 Java 버전 설정: JavaVersion.current() 또는 JavaVersion.VERSION_17, JavaVersion.VERSION_25 등 설정 가능
 * (JavaVersion.current(): 현재 실행 중인 JVM 버전)
 *
 * Java 버전에 따른 의존성 설정
 * JavaVersion.VERSION_10 이하: javax.servlet
 * JavaVersion.VERSION_11 이상: jakarta.servlet
 *
 * Jakarta EE 버전   서블릿 버전     패키지 명칭        일반적으로 사용되는 Java 버전
 * -----------------------------------------------------------------------------
 * Jakarta EE 8      Servlet 4.0    javax.servlet      Java 8, Java 11 등
 * Jakarta EE 9      Servlet 5.0    jakarta.servlet    Java 11, Java 17 등
 * Jakarta EE 10     Servlet 6.0    jakarta.servlet    Java 17, Java 21 등
 */
extra["javaVersion"] = JavaVersion.VERSION_21

/**
 * [배포 바이트코드 타겟 (Release Compatibility)]
 * javaVersion(툴체인 JDK)과 다르게 설정하면, 최신 JDK로 컴파일하면서도 이전 Java 버전과
 * 호환되는 바이트코드를 생성한다 (S2BuildUtils.configureJavaCompatibility 참고).
 * 현재는 Java 21로 컴파일하되 Java 17에서도 실행 가능하도록 17로 고정한다.
 */
extra["releaseCompatibility"] = JavaVersion.VERSION_17

/*
 * ========================================================================
 * ⭐ [동적 기능 활성화 설정 (Active Features Toggle)]
 * ========================================================================
 * 아래 'dynamicSourceInfoMap'에 정의된 기능 키(예: 'licensesInfo')를
 * 'activeFeatures' Set에 추가하면, 해당 기능에 매핑된:
 *   1) 소스 파일 (sources)
 *   2) 라이브러리 의존성 (dependencies)
 *   3) 라이선스 문서 (licenses)
 * 가 빌드 파이프라인에 자동으로 활성화(포함)되어 컴파일 및 패키징됩니다.
 *
 * 💡 반대로 'activeFeatures'에서 해당 기능 키를 제외(제거)하면:
 *   - 관련 소스 파일과 라이브러리 의존성, 라이선스가 빌드에서 완전히 비활성화(제외)되어
 *   - 특정 대용량 의존성이나 불필요한 서드파티 라이브러리를 배제한 초경량 배포용 아티팩트를 구성할 수 있습니다.
 *
 * 📦 S2PdfUtil(PDF 스탬프·쪽 번호·병합)은 PDFBox 를 compileOnly 로 쓴다 (사용자가 추가). 문서 변환 기능은 이 프로젝트에 없다.
 */
extra["activeFeatures"] = setOf("licensesInfo")

/**
 * [동적 기능 소스 정보 (Feature Toggles Definition)]
 * - 각 기능(Feature) 키별로 결합될 소스 파일(sources), 라이브러리 의존성(dependencies), 라이선스(licenses) 정보 정의
 * - 'activeFeatures'에 등록된 키의 항목들만 선별적으로 빌드 파이프라인에 동적 주입됨
 */
extra["dynamicSourceInfoMap"] = mapOf(
    "licensesInfo" to mapOf(
        "licenses" to listOf(
            "README.md",
            "README.ko.md",
            "LICENSE",
            "licenses/LICENSE-APACHE-2.0",
            "licenses/LICENSE-EPL-2.0",
            "licenses/LICENSE-MIT",
            "licenses/LICENSE-UUID-CREATOR-MIT",
            "licenses/LICENSE-JSCH-BSD",
            "licenses/LICENSE-JZLIB-BSD",
            "licenses/LICENSE-JBCRYPT-ISC",
            "licenses/LICENSE-NAYUKI-QR-MIT",
            "licenses/NOTICE"
        )
    )
)

/*
 * 기본 제외 소스 목록 (항상 제외되는 파일들)
 */
extra["excludedSources"] = emptySet<String>()

/*
 * 빌드 완료 후 결과물을 테스트할 클래스 지정 (shadowJar 실행 후 testArtifact 태스크로 수행됨, 여러 개 지정 가능)
 */
extra["artifactTestClassNames"] = emptyList<String>()

/**
 * [기준 Java 버전: Artifact ID 생성 기준]
 * javaVersion이 baselineJavaVersion과 다를 경우 아티팩트 ID에 접미사 추가
 */
extra["baselineJavaVersion"] = JavaVersion.VERSION_21


// ========================================================================
// ⭐ [상수 및 환경 설정 (Constants & Environment)]
// 프로젝트 구조나 외부 환경과 관련된 설정 (변경 빈도 낮음)
// ========================================================================

val javaSrcRoot = "src/main/java"
val resourcesSrcRoot = "src/main/resources"
// JAVA_SRC_ROOT는 S2BuildUtils가 .java <-> .java.txt 소스 토글에 읽어가므로 extra로 노출한다.
extra["JAVA_SRC_ROOT"] = javaSrcRoot


// ========================================================================
// ⭐ [빌드 로직 (Build Logic & Calculations)]
// 위 설정값들을 기반으로 실제 빌드에 필요한 값 계산 및 유틸리티 호출
// ※ 특별한 이유가 없다면 수동 수정 지양
// ========================================================================

/*
 * [Java 버전 오버라이드]
 * -PtargetJavaVersion=21 옵션으로 덮어쓰기 가능
 */
if (project.hasProperty("targetJavaVersion")) {
    extra["javaVersion"] = JavaVersion.toVersion(project.findProperty("targetJavaVersion")!!)
}

/*
 * [동적 기능 모듈 오버라이드]
 * -PtargetSources=S2PdfUtil,OtherFeature 옵션으로 덮어쓰기 가능
 */
if (project.hasProperty("targetSources")) {
    val targetSourcesVal = project.findProperty("targetSources")
    val sources = targetSourcesVal.toString().split(",")
    extra["activeFeatures"] = sources.map { it.trim() }.toSet()
}


// ========================================================================
// ⭐ [단일 프로젝트 구성]
// ========================================================================

// JAR 패키징 명시적 필터링(아래)에서 사용하기 위해 activeFeatures를 별도로 캐스팅해 둔다.
@Suppress("UNCHECKED_CAST")
val projectActiveFeatures = extra["activeFeatures"] as Set<String>

/**
 * 의존성 저장소 — Maven Central 을 먼저 찾고, 없을 때만 GitHub Packages(devershq/packages)에서 찾는다.
 * s2-core 처럼 Central 에 올리기 전 버전을 GitHub Packages 에만 올려 둔 경우에도 받게 하기 위함.
 * Central 이 먼저라 Central 에 있는 버전은 토큰 없이 받는다(인증 실패는 다음 저장소로 넘어가지 않고 빌드를 멈추므로 순서가 중요).
 * 인증: gpr.user / gpr.key(read:packages) 또는 환경 변수 GITHUB_ACTOR / GITHUB_TOKEN(CI). devers2 묶음만 여기서 찾는다.
 * CI 는 GITHUB_TOKEN 에 비밀값 PACKAGES_READ_TOKEN(classic, read:packages 만)을 넣는다 — Actions 기본 GITHUB_TOKEN 은
 * 다른 저장소(devershq/packages)의 Maven 패키지를 읽지 못한다. 공개 저장소는 조직 비밀값, 비공개 저장소는 저장소 비밀값.
 */
fun RepositoryHandler.s2DependencyRepositories() {
    mavenCentral()
    // 스냅샷(-SNAPSHOT)은 Central 의 따로 있는 저장소에서 받는다 (토큰 없음, 90일 뒤 지워짐)
    maven("https://central.sonatype.com/repository/maven-snapshots/") {
        mavenContent {
            snapshotsOnly()
            includeGroupByRegex("io\\.github\\.devers2(\\..+)?")
        }
    }
    maven("https://maven.pkg.github.com/devershq/packages") {
        name = "s2Packages"
        credentials {
            username = providers.gradleProperty("gpr.user").orElse(providers.environmentVariable("GITHUB_ACTOR")).orNull
            password = providers.gradleProperty("gpr.key").orElse(providers.environmentVariable("GITHUB_TOKEN")).orNull
        }
        content { includeGroupByRegex("io\\.github\\.devers2(\\..+)?") }
    }
}

repositories {
    s2DependencyRepositories()
}

sourceSets {
    main {
        java.setSrcDirs(listOf(javaSrcRoot))
        resources.setSrcDirs(listOf(resourcesSrcRoot))
    }
}

// 프로젝트 통합 설정
S2BuildUtils.configureProject(project)

// 저작권 연도 업데이트 (수정이 필요한 경우에만 파일 IO 발생)
S2BuildUtils.updateCopyright(
    project,
    arrayOf(
        javaSrcRoot,
        "src/main/kotlin",
        "src/main/python",
        resourcesSrcRoot,
        "src/main/webapp",
        "README.md",
        "README.ko.md",
        "build.gradle.kts"
    )
)

// 컴파일러 옵션(인코딩, -parameters)은 s2-build-support 플러그인이 apply 시 자동 처리한다.

/*
 * [표준 라이브러리 배포 설정 (원콜)]
 * 아티팩트 ID 접미사, 툴체인/source-target 호환성(javaVersion → releaseCompatibility),
 * Javadoc/Sources JAR, "mavenJava" Publication(POM 라이선스/개발자/SCM 포함),
 * CentralPortal 리포지토리 등록(+서명)을 한 번에 처리한다.
 * GitHub Packages(devershq/packages — s2-util·s2-docflow 와 같은 공용 비공개 저장소)에도 올릴 수 있게 함께 등록한다.
 *
 * 실행 (대상을 반드시 골라서 실행한다. 되돌릴 수 없는 Central 배포가 섞이지 않도록 그냥 publish 는 막는다 — 맨 아래):
 *   ./gradlew publishToMavenLocal        로컬 확인
 *   ./gradlew publishToGitHubPackages    GitHub Packages(devershq/packages, 비공개 — 지울 수 있음). 인증: gpr.user / gpr.key(write:packages)
 *   ./gradlew publishToMavenCentral      Maven Central (Central Portal 업로드 후 포털에서 수동 배포 승인)
 *   ./gradlew publish -PpublishAll=true  두 곳 모두 (정말 필요할 때만)
 * 스냅샷(-SNAPSHOT)은 develop 에서만, 정식 번호는 main 에서만 올라간다. 스냅샷은 같은 번호를 덮어쓰며, Central 에도 포털 승인 없이 바로 올라간다.
 * 의존하는 s2-core(gradle/libs.versions.toml 의 s2-util 버전)가 같은 곳에 먼저 올라가 있어야 받아 쓸 수 있다.
 */
S2BuildUtils.configureLibraryPublishing(
    project,
    project.name,
    "S2 Kit - Shared Java and web modules (documents, files, paging, front-end) built on s2-util",
    "https://github.com/devershq/s2-kit"
)
S2BuildUtils.configureGitHubPackagesRepository(project, "devershq", "packages")

// JUnit 5(Jupiter) 플랫폼 사용 + 테스트 JVM 인코딩 강화 (S2BuildUtils.configureTestDefaults)
S2BuildUtils.configureTestDefaults(project)

// 'Tasks → other → copyDependencies' 실행 시 지정 디렉토리로 의존성 복사
S2BuildUtils.registerCopyDependenciesTask(project)


// --------------------------------------------------------------------------------------
// README 파일 버전 & 의존성 가이드 업데이트 (정규식 패턴 문자열로 전달)
// --------------------------------------------------------------------------------------
S2BuildUtils.updateReadmeWithVersionAndDependencies(project, "^README(\\..+)?\\.md$")


// ========================================================================
// ⭐ [의존성 설정]
// ========================================================================

dependencies {
    /**
     * implementation: 컴파일 및 런타임 시 모두 사용함
     * - 해당 의존성이 프로젝트의 빌드 결과물(JAR)에 직접적인 영향을 미침
     * - 이 라이브러리를 사용하는 다른 프로젝트(상위 모듈)에는 의존성이 노출되지 않음 (API 캡슐화)
     * - 런타임에 반드시 필요한 라이브러리인 경우 이 방식을 사용함
     */
    implementation(libs.jsch) // SFTP
    implementation(libs.commons.pool2) // Object Pooling

    // LZ4 압축 알고리즘: xxHash 사용을 위해 추가
    implementation(libs.lz4)

    /*
     * 표준 UUID 생성 라이브러리 (v1~v7 지원, RFC 9562)
     * v4: 완전 무작위 (java.util.UUID 호환)
     * v7: 시간순 정렬 가능 + 난수 (DB 성능/보안 최적)
     * v1: 시간순 정렬 가능하나 보안(MAC 노출) 취약 미사용 권장
     */
    implementation(libs.uuid.creator)
    implementation(libs.jsoup) // S2HtmlSanitizer — 에디터 HTML 을 허용한 태그·속성만 남기도록 정리

    /**
     * api: 컴파일 및 런타임 시 모두 사용하며, 소비자 프로젝트에도 transitive dependency로 노출됨
     * - s2-kit 전체에서 핵심적으로 사용 (26개 파일, 80+ import)하므로 반드시 런타임에 필요함
     * - api로 선언함으로써 소비자가 s2-core를 별도로 선언하지 않아도 자동으로 포함됨
     * - JAR 크기에는 영향 없음 (Shadow 플러그인 미사용 상태이므로 번들링 없이 POM에만 기록됨)
     */
    api(libs.s2.core)
    compileOnly(libs.jsr305) // JSR-305 (@Nullable 등 Spring 애너테이션 메타데이터 인식 및 Javadoc When.MAYBE 경고 방지)
    compileOnly(libs.spring6.context) // Java 17 이상으로 개발하므로 Spring 6 및 Spring Boot 3 계열이 표준
    compileOnly(libs.spring6.tx) // S2TransactionalFiles — 트랜잭션을 쓰는 Spring 앱에는 이미 있음
    compileOnly(libs.spring6.web) // Java 17 이상으로 개발하므로 Spring 6 및 Spring Boot 3 계열이 표준
    compileOnly(libs.spring6.webmvc) // S2StaticResourcesConfiguration(지문 주소로 정적 파일 내보내기) — Spring MVC 앱에서만 등록됨
    compileOnly(libs.jakarta.servlet.api) // Java 17 이상으로 개발하므로 jakarta 가 표준
    compileOnly(libs.jakarta.servlet.jsp) // Java 17 이상으로 개발하므로 jakarta 가 표준
    compileOnly(libs.aspectj.weaver)
    // Apache PDFBox 3.x (Apache 2.0): S2PdfUtil 스탬프·쪽 번호·PDF 병합. 사용자가 직접 추가 (S2PdfUtil 첫 사용 시 안내)
    compileOnly(libs.pdfbox)
    compileOnly(libs.bucket4j.core) // S2RateLimiter — 쓰는 앱이 추가
    // AWS SDK S3 (Apache 2.0): S2S3FileManagerImpl — AWS S3 와 S3 호환 저장소(Oracle·R2·MinIO 등). 사용자가 직접 추가 (첫 사용 시 안내)
    compileOnly(libs.aws.s3)
    compileOnly(libs.aws.url.connection.client)

    /**
     * testImplementation: 테스트 컴파일 및 런타임 시 모두 사용
     * - 테스트 코드에서 사용하는 라이브러리인 경우 이 방식을 사용
     */
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.s2.core)
    testImplementation(libs.bucket4j.core) // S2RateLimiter 시험
    testImplementation(libs.jakarta.servlet.api) // S2PaginationTag 시험 (TagSupport)
    testImplementation(libs.jakarta.servlet.jsp)
    testImplementation(libs.spring6.context) // S2AnnotationResolver 시험
    testImplementation(libs.spring6.tx) // S2TransactionalFiles 시험
    testImplementation(libs.spring6.web)
    testImplementation(libs.spring6.webmvc) // S2StaticResourcesConfiguration 시험
    testImplementation(libs.spring6.test) // MockMvc
    testImplementation(libs.sshd.sftp) // SFTP 통합 시험용 내장 SSH 서버 (Apache MINA SSHD)
    testImplementation(libs.pdfbox) // S2PdfUtil 시험
    testImplementation(libs.imageio.webp) // S2PdfUtil WebP 시험
    testImplementation(libs.aws.s3) // S2S3FileManagerImpl 시험
    testImplementation(libs.aws.url.connection.client)
    testImplementation(libs.testcontainers.junit.jupiter) // S3 호환 시험 서버(Adobe S3Mock) 컨테이너 — Docker·Podman 이 없으면 건너뜀
}

// ========================================================================
// ⭐ [서브 프로젝트 구성] ※ subprojects { ... } 안에서의 project 는 서브 프로젝트를 가리킨다.
// ========================================================================
subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")
    apply(plugin = rootProject.libs.plugins.s2.build.support.get().pluginId)
    apply(plugin = "signing")

    if (rootProject.plugins.hasPlugin("com.github.johnrengelman.shadow")) {
        apply(plugin = rootProject.libs.plugins.shadow.get().pluginId)
    }

    group = rootProject.group
    if (version == "unspecified") {
        version = rootProject.version
    }

    repositories {
        s2DependencyRepositories()
    }

    val subJavaSrcRoot = rootProject.extra["JAVA_SRC_ROOT"] as String

    configure<SourceSetContainer> {
        named("main") {
            java.setSrcDirs(listOf(subJavaSrcRoot))
            resources.setSrcDirs(listOf("src/main/resources"))
        }
    }

    // 프로젝트 통합 설정
    S2BuildUtils.configureProject(project)

    // 저작권 연도 업데이트 (수정이 필요한 경우에만 파일 IO 발생)
    S2BuildUtils.updateCopyright(
        project,
        arrayOf(
            subJavaSrcRoot,
            "src/main/resources",
            "README.md",
            "build.gradle.kts"
        )
    )

    S2BuildUtils.configureLibraryPublishing(
        project,
        project.name,
        "S2 Kit - ${project.name} module",
        "https://github.com/devershq/s2-kit"
    )

    S2BuildUtils.configureTestDefaults(project)
    S2BuildUtils.registerCopyDependenciesTask(project)
    S2BuildUtils.updateReadmeWithVersionAndDependencies(project, "^README(\\..+)?\\.md$")
}

// 픽셀 상한(1억) 시험은 그림 하나에 400MB 를 써서, 기본 힙(512MB)에서는 다른 시험이 남긴 메모리에 따라 가끔 실패한다
tasks.withType<Test>().configureEach { maxHeapSize = "1g" }

// --------------------------------------------------------------------------------------
// 시험 실행 JDK 지정: -Ps2.testJavaVersion=17 이면 컴파일(툴체인 JDK 21, --release 17)은 그대로 두고
// 시험만 해당 JDK 에서 실행한다 (s2-util 과 같은 방식). CI 의 Java 17·25 작업이 그 런타임을 실제로 시험하도록 쓴다.
// --------------------------------------------------------------------------------------
providers.gradleProperty("s2.testJavaVersion").orNull?.let { testJavaVersion ->
    tasks.withType<Test>().configureEach {
        javaLauncher.set(
            project.extensions.getByType<JavaToolchainService>().launcherFor {
                languageVersion.set(JavaLanguageVersion.of(testJavaVersion))
            }
        )
        // CI 가 이 줄로 시험 JDK 를 확인한다
        doFirst { logger.lifecycle("[s2.testJavaVersion] Test JDK: ${javaLauncher.get().metadata.languageVersion}") }
    }
}

// ========================================================================
// ⭐ [배포 JS 의 주석 비우기] 배포되는 JS 는 절반이 주석이라, jar 에 넣을 때 줄 전체가 주석인 곳을 빈 줄로 바꾼다(첫 주석인 저작권은 남김).
//   - 코드와 줄 번호는 그대로라, 브라우저 오류에 나오는 줄 번호가 원본(저장소·sources.jar)과 같다.
// ========================================================================
tasks.processResources {
    doLast {
        // 문자열·템플릿·정규식은 통째로 건너뛰므로 그 안의 주석처럼 생긴 글자는 건드리지 않는다
        val token = Regex(
            """(?m)(^[ \t]*+(?:/\*[\s\S]*?\*/|//.*)[ \t]*$)|//.*|/\*[\s\S]*?\*/|`(?:\\[\s\S]|[^`\\])*+`""" +
                """|"(?:\\.|[^"\\\n])*+"|'(?:\\.|[^'\\\n])*+'""" +
                """|(?<=[(,=:\[!&|?{};+*%~^<>-]\s{0,99}|return\s)/(?:\\.|\[(?:\\.|[^\]\\\n])*+]|[^/\\\n\[])++/"""
        )
        val licenseLine = " * For more information, please see the LICENSE file in the root directory."
        val sourceLine = " * Comments are blanked out in this copy. Documented source with the same line numbers: https://github.com/devershq/s2-kit"
        destinationDir.walk().filter { it.extension == "js" && it.parentFile.name != "vendor" }.forEach { file ->
            file.writeText(token.replace(file.readText()) { match ->
                val commentOnly = match.groups[1] != null && match.range.first > 0
                if (commentOnly) "\n".repeat(match.value.count { it == '\n' }) else match.value
            }.replaceFirst(licenseLine, sourceLine))
        }
    }
}

// ========================================================================
// ⭐ [JS 시험] 배포되는 JS(src/main/resources 아래)를 node 내장 시험 실행기(node --test)로 확인한다.
//   - 시험: src/test/js/*.test.mjs (의존성 없음). 날짜 시험이 시간대를 타므로 TZ=Asia/Seoul 로 실행한다.
//   - node 18 이상이 없으면 경고만 하고 건너뛴다. 단, CI(환경 변수 CI=true)에서는 실패시켜 시험이 조용히 빠지지 않게 한다.
// ========================================================================
val jsTest by tasks.registering {
    group = "verification"
    description = "Runs the JavaScript tests in src/test/js with node --test."
    val testDir = layout.projectDirectory.dir("src/test/js")
    val jsDir = tasks.processResources.map { it.destinationDir } // 배포되는 JS 전체 (es2020 시험이 모두 검사)
    val josaCases = layout.projectDirectory.file("src/test/resources/josa-cases.json") // 자바 시험과 함께 쓰는 사례
    val workDir = layout.buildDirectory.dir("js-test/src")
    val stamp = layout.buildDirectory.file("js-test/passed")
    val ci = providers.environmentVariable("CI").map { it.equals("true", ignoreCase = true) }.orElse(false)
    inputs.dir(testDir)
    inputs.dir(jsDir)
    inputs.file(josaCases)
    outputs.file(stamp)
    doLast {
        // jar 에 들어갈 파일(주석을 비운 것)로 시험하도록, 시험의 상대 경로(../../main/resources)가 맞는 폴더에 모은다
        val work = workDir.get().asFile
        work.deleteRecursively()
        testDir.asFile.copyRecursively(work.resolve("test/js"))
        josaCases.asFile.copyTo(work.resolve("test/resources/josa-cases.json"))
        jsDir.get().copyRecursively(work.resolve("main/resources"))
        val tests = work.resolve("test/js").listFiles()?.filter { it.name.endsWith(".test.mjs") }?.sortedBy { it.name }.orEmpty()
        if (tests.isEmpty()) {
            return@doLast
        }
        val nodeMajor = try {
            val version = ProcessBuilder("node", "--version").redirectErrorStream(true).start()
            val text = version.inputStream.bufferedReader().readText().trim()
            if (version.waitFor() == 0) text.removePrefix("v").substringBefore('.').toIntOrNull() else null
        } catch (e: java.io.IOException) {
            null
        }
        if (nodeMajor == null || nodeMajor < 18) {
            val message = "node 18 이상을 찾지 못해 JS 시험(src/test/js)을 건너뜁니다."
            if (ci.get()) {
                throw GradleException("$message CI 에서는 node 가 필요합니다.")
            }
            logger.warn("⚠️ $message")
            return@doLast
        }
        val builder = ProcessBuilder(listOf("node", "--test") + tests.map { it.absolutePath })
            .directory(work.resolve("test/js"))
            .redirectErrorStream(true)
        builder.environment()["TZ"] = "Asia/Seoul"
        val process = builder.start()
        // 데몬에서 돌므로 출력은 직접 읽어 Gradle 로그로 넘긴다 (성공하면 요약만, 실패하면 전체)
        val output = process.inputStream.bufferedReader().readText()
        val exit = process.waitFor()
        if (exit != 0) {
            logger.error(output)
            throw GradleException("JS 시험이 실패했습니다 (node --test 종료 코드 $exit). 위 출력을 확인하세요.")
        }
        logger.lifecycle(
            "JS 시험 통과: " + output.lines().filter { it.startsWith("ℹ tests") || it.startsWith("ℹ pass") }
                .joinToString(", ") { it.removePrefix("ℹ ").trim() }
        )
        stamp.get().asFile.apply {
            parentFile.mkdirs()
            writeText("passed\n")
        }
    }
}

// ========================================================================
// ⭐ [Spring 버전별 시험] Spring 6.2 로 컴파일한 클래스를 다시 컴파일하지 않고 지원하는 가장 낮은 버전(6.0)과 Spring 7 에서 실행한다.
//   - HttpHeaders 가 Map 이 아니게 된 것, 6.0 에 없는 메서드를 부르는 것처럼 "컴파일은 되는데 실행에서 깨지는" 문제는 이렇게 해야만 잡힌다.
//   - Spring 에 기대는 시험만 돌린다. 새 시험을 더하면 아래 filter 에도 넣는다.
// ========================================================================
fun registerSpringTest(name: String, label: String, versions: Map<String, String>): TaskProvider<Test> {
    val runtime = configurations.create("${name}Runtime") {
        description = "Test runtime classpath with $label instead of the Spring version used to compile."
        isCanBeConsumed = false
        extendsFrom(configurations.testImplementation.get(), configurations.testRuntimeOnly.get())
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        }
        resolutionStrategy.eachDependency {
            versions[requested.group]?.let { useVersion(it) }
        }
    }
    return tasks.register<Test>(name) {
        group = "verification"
        description = "Runs the Spring-dependent tests, compiled against Spring 6.2, on $label."
        testClassesDirs = sourceSets.test.get().output.classesDirs
        classpath = sourceSets.test.get().output + sourceSets.main.get().output + runtime
        useJUnitPlatform()
        filter {
            includeTestsMatching("io.github.devers2.s2kit.spring.*")
        }
    }
}

val spring60Test = registerSpringTest(
    "spring60Test", "Spring 6.0", mapOf(
        "org.springframework" to libs.versions.spring.framework.min.get(),
    )
)
val spring7Test = registerSpringTest(
    "spring7Test", "Spring 7", mapOf(
        "org.springframework" to libs.versions.spring.framework.get7().get(),
    )
)

tasks.named("check") {
    dependsOn(jsTest, spring60Test, spring7Test)
}

// --------------------------------------------------------------------------------------
// [배포 대상 고르기] — 위 "실행" 주석 참고
// --------------------------------------------------------------------------------------
val githubPackagesTask = "publishMavenJavaPublicationToS2-packagesRepository"
val centralTask = "publishMavenJavaPublicationToCentralPortalRepository"

tasks.register("publishToGitHubPackages") {
    group = "publishing"
    description = "Publishes to GitHub Packages (devershq/packages) | GitHub Packages(devershq/packages)에 배포"
    dependsOn(githubPackagesTask)
}

tasks.register("publishToMavenCentral") {
    group = "publishing"
    description = "Uploads to the Maven Central Portal | Maven Central Portal 에 업로드"
    dependsOn(centralTask)
}

// A bare `publish` would go to both places at once | 그냥 publish 는 두 곳에 동시에 배포되므로 막는다
gradle.taskGraph.whenReady {
    val toCentral = allTasks.any { it.name == centralTask }
    val toGitHub = allTasks.any { it.name == githubPackagesTask }
    if (toCentral && toGitHub && findProperty("publishAll")?.toString() != "true") {
        throw GradleException(
            "배포 대상을 골라 주세요: ./gradlew publishToGitHubPackages 또는 ./gradlew publishToMavenCentral " +
                "(두 곳 모두: ./gradlew publish -PpublishAll=true) | Choose a target: publishToGitHubPackages or " +
                "publishToMavenCentral (both: publish -PpublishAll=true)"
        )
    }
}
