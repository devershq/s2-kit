# s2-kit — Shared Java and Web Modules

🌐 **English** | [한국어](README.ko.md)

[![Java CI](https://github.com/devershq/s2-kit/actions/workflows/ci.yml/badge.svg)](https://github.com/devershq/s2-kit/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.devers2.internal/s2-kit?color=brightgreen&label=Maven%20Central)](https://central.sonatype.com/artifact/io.github.devers2.internal/s2-kit)
[![Java 17+](https://img.shields.io/badge/Java-17%2B-blue?logo=openjdk)](https://openjdk.org/)
[![License](https://img.shields.io/badge/License-Apache%202.0-orange.svg)](./LICENSE)

> **Shared team modules** built on [s2-util](https://github.com/devershq/s2-util) (`s2-core`): files, pagination,
> Spring and servlet helpers, PDF stamps and page numbers, and front-end JS/CSS. Formerly `s2-support`.

---

## 📖 Overview

`s2-kit` consolidates frequently used helper modules and boilerplate reductions tailored to practical Java/Spring application development. It covers file management, pagination, Spring context utilities, JSON/encryption/image helpers, and more.

---

## 🧭 About This Library

- **What it is:** common modules shared across personal and team projects. The repository is public and the artifact is on
  Maven Central, but it does not aim to support every environment like a general-purpose library. That is what `internal`
  in the group ID means.
- **Compatibility:** versions follow `major.minor.patch`. Patch releases fix, minor releases add features and stay compatible.
  Breaking changes happen only in major releases and are listed in the [CHANGELOG](./CHANGELOG.md) with ⚠️ and how to move.
- **Foundation:** brings in `s2-core` (s2-util). See the [s2-util CHANGELOG](https://github.com/devershq/s2-util/blob/main/CHANGELOG.md)
  for its changes.
- **What some features need:**
  - PDF stamps, page numbers and merging (`S2PdfUtil`): add Apache PDFBox (`org.apache.pdfbox:pdfbox`). Converting documents
    (Office, HTML) to PDF is not part of this library.
  - S3 and S3-compatible storage (`S2S3FileManagerImpl`): add `software.amazon.awssdk:s3` and
    `software.amazon.awssdk:url-connection-client`.
  - Optional dependencies (Spring, Servlet, SFTP, etc.): add only what you use. The list is at the end of this document.
    Spring 6.0 or later works (tested on 6.0, 6.2 and 7). Keep the version your application uses; it need not match the list.
- **Contact:** GitHub Issues or [eseungsu.dev@gmail.com](mailto:eseungsu.dev@gmail.com).

### 🔀 Moving from s2-support

Projects on `s2-support` 1.x change the following. `s2-support` 1.x stays on Maven Central but receives no more fixes.

| Item | Before (`s2-support` 1.x) | Now (`s2-kit` 1.0.0) |
| :--- | :--- | :--- |
| Coordinates | `io.github.devers2.internal:s2-support` | `io.github.devers2.internal:s2-kit` |
| Packages | `io.github.devers2.s2util.{support,file,pagination,spring,model}` | `io.github.devers2.s2kit.{...}` |
| Front-end resources | `/s2-util/js/s2.util.js`, `/s2-util/css/...` | `/s2-kit/js/s2.util.js`, `/s2-kit/css/...` |

- Unchanged: the `s2-core` packages (`io.github.devers2.s2util.core`, `.json`, `.log`, ...), class names, JS file names and API
  (`S2Util`, ...), JSP tag URIs, and the `s2.validator.js` path (`/s2-util/js/`, part of `s2-validator`).
- Packages and paths can be changed in one go:

```bash
grep -rlE 'devers2\.s2util\.(support|file|pagination|spring|model)\b|/s2-util/(js/s2\.(util|date|loading|dropzone)|css/)' src \
  | xargs sed -i -E 's/devers2\.s2util\.(support|file|pagination|spring|model)\b/devers2.s2kit.\1/g;
                     s#/s2-util/(js/s2\.(util|date|loading|dropzone)\.js|css/)#/s2-kit/\1#g'
```

- For the other changes since 1.1.5 (including ⚠️ compatibility), see the [CHANGELOG](./CHANGELOG.md).

---

## ✨ Key Utilities

- **📁 File Management** — Local and remote (SFTP/JSch, Spring) file operations via `FileManager`, `S2File`, `S2RemoteFile`;
  `S2UploadQueue` sends bulk and large uploads in the background with retries that resume
- **📄 Pagination** — Ready-to-use `S2PaginationInfo`, `S2PaginationTag`, and `S2SearchVO` for list/search UIs, plus keyset pagination (`S2Keyset`) for infinite scroll
- **🍃 Spring Utilities** — `S2ContextUtil` (AOP join point parameters), `S2AnnotationResolver`, `S2TransactionalFiles` (deletes stored files when the transaction rolls back) for Spring-based apps
- **🔧 General Helpers** — `S2RestApiUtil` (REST calls without Spring), `S2HashUtil`, `S2EncryptionUtil`, `S2ImageUtil`, `S2Canvas`, `S2HtmlSanitizer`, `S2WebPush`·`S2WebPushSender`, `S2Totp`, `S2RateLimiter`, `S2TypeUtil`, `S2CollectionUtil`, `S2StreamUtil`, `S2ServletUtil`, `S2QueryStringUtil`, `S2Uuid`
- **🗂️ Data Structures** — `S2LruMap` (LRU cache backed by `LinkedHashMap`)
- **📑 PDF Post-processing** — `S2PdfUtil`: text, page number, image and QR stamps, watermarks, PDF and image merging, page count and page images (Apache PDFBox, optional)
- **💬 Messages for Users** — failures a user may see carry a message key, shown in the request's language (English, Korean)
- **🌐 Front-end** — `s2.util.js` (fetch, templates, forms, dialogs), `s2.date.js`, `s2.editor.js` (Tiptap rich-text editor), `s2.image.js` (picking photos, shrinking them before upload), `s2.push.js` + `s2.push.sw.js` (Web Push), `s2.pwa.js` (add to home screen), loading and drop-zone scripts with CSS (ES2020 modules)

---

## 🚀 Quick Start

### 1. Installation

Add the following dependency to your `build.gradle` or `pom.xml`.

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

#### Optional Companion Modules (`s2-validator`, `s2-validator-plugin`, `s2-jpa`)

> [!NOTE]
> `s2-kit` automatically includes **`s2-core`** as an `api` (transitive) dependency, so core reflection, caching, date/string, and thread utilities are immediately available out-of-the-box.

Depending on your application's requirements, you can optionally include companion modules from the **[s2-util suite](https://github.com/devershq/s2-util)**:

| Module | Type & Coordinates | Key Features & Purpose |
| :--- | :--- | :--- |
| **`s2-validator`** | Library<br>`io.github.devers2:s2-validator:2.3.0` | **Cross-Platform Dynamic Validator**<br>• Author validation rules once in Java and synchronize seamlessly with client-side JavaScript (`s2.validator.js`).<br>• 30+ built-in rules (email, phone, date, etc.) with smart Korean particle interpolation (`{0|은/는}`).<br>• Fluent chaining API, conditional validation (`when`/`and`), nested/collection object validation.<br>• Seamless Spring MVC integration via `S2BindValidator` (`BindingResult`). |
| **`s2-validator-plugin`** | Gradle Plugin<br>`id 'io.github.devers2.validator' version '2.3.0'` | **Compile-Time Field Validation** *(Optional companion for `s2-validator`)*<br>• AST-based static analysis during build (`compileJava`).<br>• Inspects `.field("fieldName")` in `S2Validator.<DTO>builder()` to verify fields exist on the target DTO class, preventing field mismatches or refactoring regressions before runtime.<br>• Zero configuration required (Gradle only). |
| **`s2-jpa`** | Library<br>`io.github.devers2:s2-jpa:2.3.0` | **Dynamic JPQL Query Builder**<br>• Template-based dynamic query construction using `S2Jpql` with `{{=key}}` placeholders.<br>• Fluent conditional parameter and clause binding (`bindClause`, `bindParameter`, `bindOrderBy`).<br>• Safe LIKE search with `LikeMode` (ANYWHERE, START, END) preventing injection. |
| **`s2-util`** *(Bundle)* | Library<br>`io.github.devers2:s2-util:2.3.0` | **Do not combine with s2-kit.**<br>• The bundle carries the `s2-core` classes inside its JAR, so they would sit on the classpath twice next to the `s2-core` that `s2-kit` brings.<br>• With `s2-kit`, add the individual modules above (`s2-validator`, `s2-jpa`). |

**Example Dependency Setup (Gradle):**

```groovy
// build.gradle
plugins {
    id 'java'
    // [Optional] Compile-time field validation plugin for S2Validator (Gradle only, declared separately from libraries)
    id 'io.github.devers2.validator' version '2.3.0'
}

dependencies {
    // Base: s2-kit (s2-core is included automatically)
    implementation 'io.github.devers2.internal:s2-kit:1.4.0'

    // [Optional] PDF stamps, page numbers and merging (S2PdfUtil)
    // implementation 'org.apache.pdfbox:pdfbox:3.0.8'

    // [Optional] Request rate limiting (S2RateLimiter)
    // implementation 'com.bucket4j:bucket4j_jdk17-core:8.23.0'

    // [Optional] Server & Client Unified Validation
    implementation 'io.github.devers2:s2-validator:2.3.0'

    // [Optional] Dynamic JPQL Queries
    implementation 'io.github.devers2:s2-jpa:2.3.0'

    // ⚠️ Not the s2-util bundle: it carries s2-core inside and would overlap with s2-kit
}
```

**Example Dependency Setup (Maven):**

```xml
<!-- Base: s2-kit (s2-core is included automatically) -->
<dependency>
    <groupId>io.github.devers2.internal</groupId>
    <artifactId>s2-kit</artifactId>
    <version>1.4.0</version>
</dependency>


<!-- [Optional] s2-validator -->
<dependency>
    <groupId>io.github.devers2</groupId>
    <artifactId>s2-validator</artifactId>
    <version>2.3.0</version>
</dependency>

<!-- [Optional] s2-jpa -->
<dependency>
    <groupId>io.github.devers2</groupId>
    <artifactId>s2-jpa</artifactId>
    <version>2.3.0</version>
</dependency>
```

### 2. Usage Examples

#### Pagination (`S2SearchVO`, `S2PaginationInfo`, `<s2:pagination>`)

```java
// S2SearchVO binds pageNo, pageUnit, orderBy, searchKeyword ... from the request
List<Board> list = boardMapper.selectList(searchVO);   // LIMIT #{pageUnit} OFFSET #{firstIndex}
long total = boardMapper.selectCount(searchVO);
S2PaginationInfo<Board> page = new S2PaginationInfo<>(searchVO, list, total);

// Sort columns: only identifiers survive; pass the allowed columns for ORDER BY ${column}
List<Map<String, String>> orderBy = searchVO.getOrderByList(List.of("REG_DT", "TITLE"));
```

```jsp
<%@ taglib prefix="s2" uri="http://ext.s2.kr/taglib/tags" %>
<s2:pagination paginationInfo="${page}" jsFunction="fn_list" jsParam="${boardType}" />
<%-- renders onclick="fn_list('notice', 2);" with jsParam escaped --%>
```

#### Keyset pagination for infinite scroll (`S2Keyset`, `S2KeysetPage`)

Loads "the rows after the last one I got" instead of "page N" — new rows don't shift later pages (no duplicates or skips) and deep pages stay fast.
The last key must be unique (usually the id). No page numbers; for a list sorted by a changing score, drop repeated ids on the client.

```java
S2Keyset keyset = S2Keyset.of(S2Keyset.desc("b.reg_dt", Timestamp.class), S2Keyset.desc("b.id", Long.class));
S2Keyset.Condition after = keyset.after(cursor);   // blank cursor = first page
List<Object> params = new ArrayList<>(after.params());
params.add(size + 1);                              // one extra row tells whether a next page exists
List<Board> rows = jdbc.query("select ... from board b where b.deleted = false" + after.and()
        + " order by " + keyset.orderBy() + " limit ?", mapper, params.toArray());
S2KeysetPage<Board> page = S2KeysetPage.of(rows, size, b -> keyset.cursor(b.regDt(), b.id()));
// page.nextCursor() goes into the "load more" URL; null on the last page.
// Previous item: keyset.before(cursor) + keyset.reverseOrderBy(), then reverse the rows.
```

#### Swipe to the next / previous item (`s2.swipe.js`)

The element follows the finger and slides out past a threshold; vertical scrolling is left alone. Swipes starting at the screen
edge (system back gesture), in inputs, carousels or while a dialog is open are ignored. ES2020. `wheel: true` also takes a horizontal two-finger
trackpad swipe (and blocks the browser's back/forward swipe meanwhile); mouse drags are not taken (text selection) — keep keys or buttons for a plain wheel.

```js
import { S2Swipe } from '/s2-kit/js/s2.swipe.js';
S2Swipe.attach(document.querySelector('main'), {
  canSwipe: (dir) => Boolean(dir === 'next' ? nextUrl : prevUrl), // nothing there: pulls a little and returns
  onSwipe: (dir) => { location.href = dir === 'next' ? nextUrl : prevUrl; },
  keys: true,                                                      // ← → too
  wheel: true,                                                     // trackpad horizontal swipe
  peek: (dir) => document.querySelector(`[data-peek="${dir}"]`)    // preview sliding in beside (optional)
});
```

`peek` makes a preview of the next / previous item slide in beside the element while dragging, like a native pager. Keep the preview
`position: fixed` and invisible by default (`visibility: hidden`); while shown it gets inline `visibility`/`transform` and
`--s2-peek-top`/`--s2-peek-left`/`--s2-peek-width` (the element's box in px) to place itself. Only `transform` changes per frame.

#### Cache browser files for a year (`S2StaticResourcesConfiguration`, fingerprinted paths)

The browser files of s2-kit and s2-util are also served under a **content-fingerprinted path** such as `/s2-kit/<fingerprint>/js/s2.util.js` and cached for a year (`immutable`).
The fingerprint is computed from the file contents when the application starts, so upgrading or patching the library never requires editing paths —
same content, same path; changed content, new path.

- The old path `/s2-kit/js/...` keeps working (`no-cache`: revalidated every time).
- An unknown fingerprint (an old page, another server during a rolling deploy) gets 404 with `no-store`; different content is never served under a fingerprint.
- Files from a directory (a local source build) or Spring Boot DevTools (`spring.web.resources.chain.cache=false`) are served with `no-cache` even under the fingerprint.
- Properties: `s2.kit.web.static.enabled` (default true), `s2.kit.web.static.libraries` (default `s2-kit,s2-util`), `s2.kit.web.static.immutable` (true/false, default automatic).
- **Mixing the old and the fingerprinted path on one page loads a module twice** — when switching, switch every import on the page. Keep the old path for a service worker's `importScripts` (a new URL means a different worker).

**How to apply**

1. **Spring Boot + Spring MVC** — enabled automatically when the dependency is present. The filter that rewrites template URLs (`ResourceUrlEncodingFilter`)
   is registered by Boot with this setting:

   ```yaml
   spring.web.resources.chain.enabled: true
   ```

2. **Spring MVC (without Boot)** — import the configuration and register the filter yourself. URLs are rewritten when they pass through `response.encodeURL`
   (Thymeleaf `@{...}`, JSP `<c:url>` / `<spring:url>`).

   ```java
   @Configuration
   @EnableWebMvc
   @Import(S2StaticResourcesConfiguration.class)
   class WebConfig { }
   // In web.xml or a WebApplicationInitializer, map
   // org.springframework.web.servlet.resource.ResourceUrlEncodingFilter to all URLs (/*)
   ```

3. **Without Spring** — nothing changes. Keep using `/s2-kit/js/...` (Servlet 3.0+ containers serve `META-INF/resources` inside jars in `WEB-INF/lib`).
   Cache headers are up to the container (Tomcat sends no `Cache-Control` by default, so browsers may cache heuristically for a while). To avoid stale files after a deploy:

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

In cases 1 and 2 the page passes the base path in a `<meta>` tag and JS builds module URLs from it (URLs written inside JS are not rewritten by the filter).
Without the `<meta>` tag it falls back to the old path, so the same code also works in case 3.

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

#### Encryption and password hashing (`S2EncryptionUtil`, `S2HashUtil`)

```java
// Many values (DB columns, list pages): a random key kept in a secret store, fast (< 1 ms per value)
SecretKey key = S2EncryptionUtil.keyFromBase64(System.getenv("APP_ENCRYPTION_KEY")); // made once by generateKey()
String encrypted = S2EncryptionUtil.encrypt("010-1234-5678", key); // "s2k1:default:..." (AES-256-GCM)
String plain = S2EncryptionUtil.decrypt(encrypted, key);           // wrong key → GeneralSecurityException

// Key rotation without downtime: the ciphertext records its key name
var keys = S2EncryptionUtil.KeyRing.builder()
        .add("default", key)                                        // old key (single-key API writes "default")
        .add("2027", newKey)
        .primary("2027")                                            // new values use the new key
        .build();
String value = keys.decrypt(encrypted);                             // old ciphertexts still read
String moved = keys.needsReencrypt(encrypted) ? keys.reencrypt(encrypted) : encrypted; // migrate gradually

// A password typed by a person, occasionally: deliberately slow (PBKDF2, ~70 ms per value)
String sealed = S2EncryptionUtil.encrypt("secret text", password); // "s2v2:..."

String stored = S2HashUtil.hash(password);                          // PBKDF2, iteration count stored
if (S2HashUtil.verify(input, stored) && S2HashUtil.needsRehash(stored)) {
    stored = S2HashUtil.hash(input);                                // upgrade 1.x hashes after login
}
```

#### PDF stamps, page numbers and merging (`S2PdfUtil`)

`S2PdfUtil` post-processes PDFs with Apache PDFBox alone (no external programs), so it works on PDFs made by any tool:
text, page number, image and QR stamps, watermarks, PDF and image merging, page count and page images. It does not convert
documents (Office, HTML) to PDF. Add PDFBox to use it:

```groovy
dependencies {
    implementation 'org.apache.pdfbox:pdfbox:3.0.8'
    // implementation 'com.twelvemonkeys.imageio:imageio-webp:3.15.2' // only for WebP images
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

// Merge PDFs in order (PDFBox disk cache keeps large documents off the heap)
try (InputStream merged = S2PdfUtil.mergePdfPaths(Path.of("cover.pdf"), Path.of("body.pdf"))) { ... }
```

- Korean text needs a Korean TrueType font: `S2PdfUtil.setDefaultFont(Path)`, or an installed one is found
  (`SYSTEM_FONT_CANDIDATES`). Without one, Korean text fails with a message instead of printing `#`.
- Results are `S2ResourceInputStream`s; closing one deletes its temporary file.

#### SFTP (`S2SftpFileManagerImpl`)

```java
// The server host key is verified against known_hosts (~/.ssh/known_hosts when null)
FileManager sftp = new S2SftpFileManagerImpl("sftp.example.com", 22, "app", "/keys/id_ed25519", null, null,
        null, null, null, "/etc/ssh/known_hosts_sftp", false);
sftp.writeFile(inputStream, "/upload/2026", "report.pdf");          // "../x" as the name is rejected
```

- Defaults suit a typical file server (4 vCPU / 8GB / 1Gbps, 2 app servers, OpenSSH defaults): up to 64 connections, 8
  opened right after creation, and at most 4 new connections at a time, so no `sshd_config` change is needed. Every value
  can be set (constructor arguments, Spring `sftp.*` properties). Each connection opens one SFTP channel at a time, so
  `MaxSessions` never needs raising.
- A full pool makes callers wait and then fail; it never opens more connections than the maximum.
- What to adjust for which symptom, starting points by size, `sshd_config` and Spring properties:
  **[SFTP-GUIDE.md](./SFTP-GUIDE.md)**.

#### S3 and S3-compatible storage (`S2S3FileManagerImpl`)

```java
// Same code for AWS S3, Oracle Cloud Object Storage, Cloudflare R2, MinIO ... — only the settings differ
FileManager s3 = new S2S3FileManagerImpl(S2S3Options.builder()
        .endpoint("https://<account>.r2.cloudflarestorage.com")   // leave out for AWS S3
        .region("auto").bucket("uploads").credentials(accessKey, secretKey)
        .pathStyle(false)                                         // true for MinIO, Oracle Cloud
        .build());
s3.writeFile(inputStream, "img/2026/11", "photo.jpg");             // key: img/2026/11/photo.jpg ("../x" is rejected)
```

- Add `software.amazon.awssdk:s3` and `software.amazon.awssdk:url-connection-client` (optional dependencies). The light JDK
  HTTP client is used even when the SDK's default clients are also on the classpath — exclude them (`apache-client`,
  `apache5-client`, `netty-nio-client` from `software.amazon.awssdk:s3`) to keep the application smaller.
- Same rules as the local and SFTP managers: without `overwrite` an existing object is never replaced — a conditional write
  (`If-None-Match: *`), so two writers racing for one name cannot both succeed on stores that support it (AWS S3, R2, ...).
  Stores without conditional writes fall back to "check, then write" (not atomic, logged once).
- The bucket is the root, so `savePath` is a relative folder; `keyPrefix` puts every object under a folder.
- Checksums are sent only when the store requires them (SDK 2.30+ adds new ones by default, which some S3-compatible stores
  reject). Without keys the SDK default credentials (environment variables, instance role) are used.
- Time limits: `connectTimeout` (2 seconds by default), `readTimeout` (30) and `maxAttempts` (3). A store that accepts
  connections but never answers holds a call for about `readTimeout` × `maxAttempts`, so lower them where someone is waiting
  for a page (e.g. 5 seconds, 2 attempts). Uploads get extra time for their size (128KB per second).
- A missing file is an `S2FileNotFoundException` (local and SFTP too); a store that cannot be used is any other
  `S2RuntimeException`.
- Up to 50 idle connections per address are reused. The JDK keeps only 5 and has just a JVM-wide setting
  (`http.maxConnections`), so it is set only when the application has not.
- Call `close()` when done.

#### Upload queue (`S2UploadQueue`)

For bursts and bulk or large uploads: the request thread only saves the file to a temporary file, and a fixed number of
background transfers send it, so neither request threads nor the file server are overloaded.

```java
// One per application; close it on shutdown (Spring: @Bean(destroyMethod = "close"))
S2UploadQueue queue = S2UploadQueue.builder(fileManager)
        .concurrency(8)            // parallel transfers = connections it uses
        .maxQueued(1000)           // more are rejected at once (S2UploadRejectedException)
        .maxFileBytes(500L << 20)  // optional size limit
        .build();

queue.submit(multipartFile.getInputStream(), "/upload/2026", storedName)
     .whenComplete((size, error) -> repository.markUploaded(id, error == null));
```

- Temporary failures are retried (3 attempts, 2s → 4s, randomized), continuing on SFTP where the transfer stopped; an
  existing file (`S2FileExistsException`) or a bad path is not. It refuses uploads when the temp disk has less than 1GB
  free (`minFreeDiskBytes`).
- Large uploads (Spring and nginx settings, sizing the queue): [SFTP-GUIDE.md §8](./SFTP-GUIDE.md#8-large-uploads-hundreds-of-mb).
- The queue is in memory: uploads unfinished at shutdown are lost, so record each result (for example a status column).

#### Files that follow the transaction (`S2TransactionalFiles`)

Stores a file inside a Spring transaction and deletes it when the transaction rolls back, so a failed upload leaves no
files that the database does not know. Works with every `FileManager` (local, SFTP, S3).

```java
@Transactional(rollbackFor = Exception.class) // by default a checked exception such as IOException commits
public void upload(List<MultipartFile> uploads) throws IOException {
    for (MultipartFile upload : uploads) {
        String storedName = S2Uuid.generateUuidV7().toString();
        S2TransactionalFiles.writeFile(fileManager, upload.getInputStream(), "/upload/2027", storedName);
        fileMapper.insert(storedName, upload.getOriginalFilename());
    }
}
```

- New files only: an existing file is refused (`S2FileExistsException`) and never touched. Give every file its own name,
  such as a UUID.
- Without a transaction on the calling thread it writes nothing and throws `IllegalStateException`. `@Async` methods and
  `S2UploadQueue` run on other threads.
- When it is unknown whether the commit succeeded (connection lost), the files are kept and their paths are logged. Files
  that cannot be deleted are logged too.
- The database connection stays in use while a file is sent. Send large files through `S2UploadQueue` instead.
- A file can still stay behind when the process is killed, when the connection to the store is lost in the middle of a
  write, and when only a savepoint (`Propagation.NESTED`) is rolled back.

#### Messages for users (`S2Localizable`)

Exception messages are English (for logs). Failures a user may see — an existing file, a full upload queue, a file too
large, an unreadable image, a password-protected PDF and so on — also carry a message key, rendered in the **request's**
language (Korean and English included; s2-util `S2Localizable`):

```java
@ExceptionHandler(Exception.class)
ResponseEntity<String> handle(Exception e, Locale locale) {
    return ResponseEntity.badRequest()
            .body(S2Localizable.localizedMessageOrDefault(e, locale)); // no key: a generic message
}
```

- Keys and texts: `io/github/devers2/s2kit/messages(_ko).properties` (`S2KitMessages`). Put the same `s2kit.*` key in
  your bundle (`S2ResourceBundle.setDefaultBasename`) to change a text. User texts never contain server paths.

#### AOP parameters (`S2ContextUtil`)

```java
@Before("@annotation(audited)")
public void audit(JoinPoint joinPoint, Audited audited) {
    // A parameter named userId, or a userId field of a VO/Map argument
    Object userId = S2ContextUtil.getJoinPointParameter(joinPoint, "userId");
}
```

#### REST calls (`S2RestApiUtil`)

Uses the JDK `HttpClient` and no Spring type, so it works the same with any Spring version and without Spring.

```java
S2RestApiUtil.Response response = S2RestApiUtil.post("https://api.example.com/users")
        .bearer(token)
        .json(Map.of("name", "Kim"))            // or form(name, value), file(name, path), body(bytes, type)
        .timeout(Duration.ofSeconds(5))         // the whole call, body included (default 30 s)
        .send();
if (response.isSuccess()) {                     // 4xx and 5xx are returned, not thrown
    UserDto user = S2JsonUtil.fromJson(response.text(), UserDto.class);
}

// Wrap a value put into the path
S2RestApiUtil.delete("https://api.example.com/users/" + S2RestApiUtil.encode(email)).bearer(token).send();
```

- `send()` throws `IOException` only when no complete answer arrived (connection failure, timeout, body over `maxResponseBytes`, default 10 MB).
- Redirects are not followed: a 3xx is returned as it is. Logs contain the host only, never the path, query or header values.
- When a web application is redeployed without restarting the JVM (a WAR on Tomcat), call `S2RestApiUtil.shutdown()` as it stops (`@PreDestroy`, `contextDestroyed`)
  so the client thread ends right away and does not keep the old application in memory. If you use SFTP, also call `S2ThreadUtil.shutdownCommonExecutor()`
  from s2-core (transfer cleanup runs on the common executor).

#### JSON Helpers (`S2JsonUtil`, s2-core)

Since `s2-core` 2.0.0, `S2JsonUtil` lives in `s2-core` (`io.github.devers2.s2util.json.S2JsonUtil`). `s2-kit` brings `s2-core` along,
so no extra dependency is needed. See the "Lightweight JSON" section of the s2-util MANUAL for details.

```java
import io.github.devers2.s2util.json.S2JsonUtil;

String json = S2JsonUtil.toJson(myObject);
MyDto dto = S2JsonUtil.fromJson(json, MyDto.class);   // throws S2JsonException on failure (never returns null)
```

#### Stacking order (`s2.util.css`, `s2.loading.css`)

Modal 3000 < loading 2147482000 < alert/confirm 2147483000 < toast 2147483100 (the browser maximum is 2147483647). To change them, set the variables in your own CSS (only the ones you need).

```css
:root {
  --s2-z-modal: 3000;
  --s2-z-loading: 2147482000;
  --s2-z-dialog: 2147483000;
  --s2-z-toast: 2147483100;
}
```

Modals stay low so that date pickers and select lists opened inside them (attached to `body`, usually at 3001-99999) show above the modal. To raise one modal that is covered by something else, use `S2Util.showModal(content, { zIndex: 50000 })`.

A `<dialog>` opened with `showModal()` sits in the browser's top layer, above any z-index. Loading, alerts, confirms and toasts are therefore placed inside the open dialog, and moved to `body` when it closes.

#### Rich-text editor (`s2.editor.js`, `S2HtmlSanitizer`)

`s2.editor.js` wraps [Tiptap](https://tiptap.dev) (MIT extensions only, bundled as `vendor/tiptap.bundle.js`, about
130KB gzip). The bundle loads on the first `S2Editor.create`, so pages without an editor do not download it. The editor
adds a toolbar (bold, italic, underline, two heading levels, lists, quote, link, image, undo/redo), keeps a form field
in sync with the HTML, counts characters, and uploads pasted, dropped or picked images through your callback.

```html
<link rel="stylesheet" href="/s2-kit/css/s2.editor.css">
<div id="body-editor"></div>
<textarea id="body" name="body" hidden></textarea> <span id="body-count"></span>
<script type="module">
  import { S2Editor } from '/s2-kit/js/s2.editor.js';
  const editor = await S2Editor.create({
    element: '#body-editor', input: '#body', counter: '#body-count', maxLength: 5000,
    placeholder: 'Write here',
    labels: { bold: 'Bold' },                        // button names (Korean by default)
    uploadImage: async (file) => (await upload(file)).url   // enables image button, paste and drop
  });
</script>
```

The editor does not cut or block text longer than `maxLength`. So that pasted text, or text written before you lowered the
limit, is not lost, it only marks the counter with the `s2-editor-over` class (red by default) and leaves the shortening to
the user. Check the length on the server with `S2HtmlSanitizer.countCharacters`, which returns the number the user saw.

Always clean the HTML again on the server, since browser checks can be bypassed. `S2HtmlSanitizer` (jsoup) keeps only
the tags the editor makes, allows `http`/`https`/`mailto` links with `rel="nofollow noopener ugc"`, and keeps images
only from the given address prefixes. `S2ImageUtil.reencodeToFit` re-encodes uploaded images (dropping EXIF metadata
such as GPS location) and shrinks them to a size limit. For photos already shrunk in the browser (`S2Image.shrink` in
`s2.image.js`), `sanitizeToFit` leaves a small, upright JPEG or PNG uncompressed again and only strips its metadata
(lossless); when it must re-encode, it writes JPEG unless the image has transparency. When thumbnails are made outside
the request (in a queue), `stripMetadata` strips the metadata without decoding the photo, in about a millisecond, so it can be
stored at once; it returns `null` when that is not enough (must be turned upright, not a JPEG or PNG, unexpected structure).

```java
private static final S2HtmlSanitizer SANITIZER = S2HtmlSanitizer.editor("/files/");

String safe = SANITIZER.sanitize(request.body());
String text = SANITIZER.toPlainText(safe);                    // for search and previews
int length = SANITIZER.countCharacters(safe);                 // the count the editor showed — to check maxLength
byte[] image = S2ImageUtil.reencodeToFit(uploaded, 2048, 2048);
byte[] photo = S2ImageUtil.sanitizeToFit(uploaded, 2048, 2048, 2 * 1024 * 1024);  // shrunk in the browser — no second encode under 2 MB
Map<Integer, byte[]> sizes = S2ImageUtil.sanitizeToFit(uploaded, List.of(2048, 1440, 640), 2 * 1024 * 1024);  // thumbnails too — decodes the photo once
byte[] clean = S2ImageUtil.stripMetadata(uploaded);           // strips metadata without decoding — if null, use sanitizeToFit
```

The bundle is rebuilt with `tools/editor-bundle/build.sh` (exact versions in its `package.json`). The script rewrites the
few ES2021+ calls to ES2020 (and fails if any ES2021+ syntax or API from `src/test/js/es-after-2020.mjs` is left), writes
the license texts of all bundled packages next to the bundle, and runs the editor in Chromium 80, the oldest supported
browser (`tools/editor-bundle/legacy-chrome.sh` downloads it once; `node tools/editor-bundle/verify-legacy.mjs` runs it alone). To update Tiptap, run
`tools/editor-bundle/update.sh <version|latest>` and follow [tools/editor-bundle/README.md](tools/editor-bundle/README.md).

#### Server-drawn images (`S2Canvas`)

For images the server draws, such as link-preview cards (`og:image`): background, cover-fit photo, rounded boxes, text
wrapped by words (Korean words are not split, like CSS `word-break: keep-all`) with an ellipsis, and PNG output. Load a
font file shipped with the application once instead of relying on the server's fonts.

```java
private static final Font BLACK = S2Canvas.loadFont(Card.class.getResourceAsStream("/fonts/Pretendard-Black.ttf"));

S2Canvas canvas = S2Canvas.create(1200, 630, Color.WHITE)
        .drawCover(coverBytes, 0, 0, 1200, 630)
        .fill(new Color(255, 255, 255, 224));                 // white veil over the photo
Font title = BLACK.deriveFont(76f);
canvas.drawLines(canvas.wrap(text, title, 1056, 2), title, Color.DARK_GRAY, 72, 140, 1.2f);
canvas.roundRect(72, 520, 240, 60, 30, Color.BLACK, null, 0);  // pill
byte[] png = canvas.toPng();
```

#### Web Push (`S2WebPush`, `S2WebPushSender`, `s2.push.js`, `s2.push.sw.js`)

Sending needs no account or third-party library: the JDK encrypts the payload (RFC 8291 `aes128gcm`) and signs a VAPID
header (RFC 8292). Make a key pair once (`S2WebPush.generateKeys()`) and keep it; pages subscribe with the public key
through `S2Push.subscribe` and the service worker imports `s2.push.sw.js`, which shows the JSON below.

```java
S2WebPushSender sender = new S2WebPushSender(publicKey, privateKey, "mailto:admin@example.com"); // thread-safe, share it, close() when the app stops
byte[] json = "{\"title\":\"Done\",\"body\":\"…\",\"url\":\"/items/1\"}".getBytes(UTF_8);
switch (sender.send(endpoint, p256dh, auth, json, Duration.ofHours(24))) {
    case SENT -> { }
    case GONE -> repository.delete(subscription);   // 404·410: the subscription is gone
    case FAILED -> { }                             // try again later
}
```

The endpoint comes from the page, so a sender made this way only sends to known browser push services (Google, Mozilla,
Microsoft, Apple); anything else is `FAILED`. Check with `S2WebPushSender.isKnownPushService(endpoint)` when saving a
subscription, and always when you make the sender with your own `HttpClient`, which does not check.

To turn it on from a page, `S2Push.ensure` does permission dialog → subscribe → save on the server → resulting state in one call.
Call it from a click handler and turn things on only when the result is `'on'`. Once the user blocks notifications (`'denied'`)
the site cannot ask again — the browser refuses without a dialog — so point them to the browser's site settings
(lock icon in the address bar → allow notifications; iPhone home screen apps: Settings → Notifications).

```js
const result = await S2Push.ensure('/sw.js', vapidPublicKey, {
  onSubscribe: (subscription) => fetch('/api/push/subscription', { method: 'POST', body: JSON.stringify(subscription), … })
});
if (result === 'on') turnOn();                         // 'prompt' (dialog closed): leave it
else if (result !== 'prompt') showHowToAllow(result);  // 'denied', 'needs-install' (iPhone: add to home screen), 'unsupported'
```

---

## ⚙️ Requirements

This project is built with **JDK 21**, but it can be used reliably in all environments running **Java 17 or higher**.

The front-end scripts (`/s2-kit/js/*.js`) are ES modules written in **ES2020**: load them with `<script type="module">`
(or `import`). Supported browsers: Chrome and Edge 80+, Firefox 74+, Safari 13.1+ (iOS 13.4+); Internet Explorer is not
supported. Older browsers cannot parse the syntax, so the scripts do not run at all. Web Push needs iOS 16.4+ (as an app added to the Home Screen).
They are checked with `node --test` (`src/test/js`) as part of `./gradlew check`.

---

## 📜 License & Copyright

This library is provided under the **Apache License 2.0**. You are free to use, modify, and distribute this software, provided that you comply with the obligations of the license (such as copyright notice and source code disclosure requirements). For detailed terms and conditions, please refer to the **[LICENSE](./LICENSE)** file.

- **Copyright 2020 - 2027 devers2 (이승수, Daejeon, Korea)**
- Contact: [eseungsu.dev@gmail.com](mailto:eseungsu.dev@gmail.com)

**Third-party Notice:** This project uses external libraries. For detailed third-party license notices, please refer to the **[licenses/NOTICE](./licenses/NOTICE)** file.

---

s2-kit Version: 1.4.0 (2026-12-26)

[//]: # 'S2_DEPS_INFO_START'

---

**To use certain functionalities (e.g., S2BindValidator), the end-user project must explicitly add the following dependencies to be available at runtime.** Failure to include these dependencies will result in a `java.lang.NoClassDefFoundError` at runtime.

**[For Gradle Users]**

```groovy
dependencies {
    // Essential runtime dependencies for optional functionalities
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

#### Request rate limiting (`S2RateLimiter`)

Per-key token buckets (member id, client IP, e-mail address …) built on Bucket4j — lock-free per request, bounded memory (idle keys are dropped,
a flood of distinct keys stays under `maxKeys`). Counts are kept per server, so use it for abuse protection and keep limits that must be exact across servers in a shared store.
Add `com.bucket4j:bucket4j_jdk17-core` to use it.

```java
S2RateLimiter pages = S2RateLimiter.builder()
        .limit(40, Duration.ofSeconds(10))   // burst
        .limit(120, Duration.ofMinutes(1))   // sustained
        .build();
S2RateLimiter.Result result = pages.tryAcquire(clientIp);
if (!result.allowed()) {
    response.setHeader("Retry-After", String.valueOf(result.retryAfterSeconds()));
    response.sendError(429);
}
```

#### Two-factor authentication (`S2Totp`)

TOTP (RFC 6238) codes that every authenticator app supports (HMAC-SHA1, 30 s, 6 digits). Create a secret, show the QR code, confirm the first code, then store the secret encrypted.

```java
String secret = S2Totp.newSecret();
String svg = S2Totp.qrSvg(S2Totp.uri("My Service", "admin", secret), 200); // rendered on the server
long step = S2Totp.verify(secret, typedCode, Instant.now().getEpochSecond()); // -1 = wrong
// store `step` and reject codes whose step is not greater (replay protection)
```
