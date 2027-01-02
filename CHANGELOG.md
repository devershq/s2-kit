# Changelog

**English** | [한국어](./CHANGELOG.ko.md)

All notable changes to `s2-kit` (formerly `s2-support`) are recorded here. The `s2-support` 1.x history continues in this file.

## [1.5.0] - Unreleased

It is used with s2-core 2.4.0. If your application uses s2-core directly, also read the **Changed** and **Removed** sections of 2.4.0 in the [s2-util changelog](https://github.com/devershq/s2-util/blob/main/CHANGELOG.md).

### Added

- `S2TransactionalFiles.writeFile(fileManager, in, savePath, saveName)`: stores a new file inside a Spring transaction and deletes it when the transaction rolls back, so a failed upload leaves no files that the database does not know.
  Works with every `FileManager` (local, SFTP, S3) and needs `spring-tx`, which an application with Spring transactions already has (README).
- `S2Util.josaDefaults.guessEnglish = true`: also picks the Korean particle after a word that ends in English or `%`, guessing from the spelling how it is read (`API는`, `URL은`, `Google로`, `100%는`). It is off by default, so the dual form (`API은(는)`) stays.
  For one call write `S2Util.appendJosa('API', '은', true)` or `S2Util.formatMessage(true, '{0|로} 로그인', 'Google')`; the value passed takes precedence over the default.
  It is a guess, wrong for about 3 in 100 loanwords. Messages made on the server are switched separately with `S2StringUtil.setGuessEnglishJosa(true)` of s2-util.
- `S2ResourceInputStream.getContentLength()`: size of a file opened over SFTP (-1 when unknown). Sent as `Content-Length` before the body, it lets the browser see a download that broke off as failed.

### Changed

- ⚠️ `S2FileUtil.deleteQuietly` now returns `boolean`: `false` only when something could not be deleted (`true` when deleted, already absent or `null`).
  The return type changed from `void`, so code compiled against 1.4.0 or earlier must be recompiled (no source change needed).
- The comments in the JS files inside the jar are blanked out (the 8 files loaded with `s2.util.js`: gzip 71 KB → 35 KB). Addresses, behavior and line numbers stay the same; the documented source is in the repository and in `-sources.jar`.

### Removed

- ⚠️ `SpringSftpConfig` and `SpringSftpFileManagerImpl`: they did the same as `S2SftpFileManagerImpl`, which is now the only one. Register `S2SftpFileManagerImpl` as a bean (SFTP-GUIDE, section 6).
  The `sftp.*` properties are no longer read automatically, and `spring-integration-sftp` can go if the application had it only to store files over SFTP.

### Fixed

- SFTP (`S2SftpFileManagerImpl`): when a slow server made a new connection take longer than the wait time (30 seconds by default), waiting requests
  took a healthy connection pool for a broken one and replaced it, which could open more connections than the limit.
- SFTP (`S2SftpFileManagerImpl`): when a new upload broke off after about 100 KB or more had been sent, the incomplete file was left on the server. It is now deleted.
- SFTP (`S2SftpFileManagerImpl`): when a server kept the connection but stopped answering, checks, deletes and folder creation hung for a long time. They now fail after about 30 seconds
  (`-Ds2.sftp.responseTimeoutMs`).
- SFTP (`S2SftpFileManagerImpl`): connecting to a server that does not answer took about 93 seconds to fail, retries included. The connect and auth timeout is now separate from the wait for a free connection (still 30 seconds)
  and is 15 seconds, so it fails after about 47 seconds (`-Ds2.sftp.connectTimeoutMs`).
- SFTP (`S2SftpFileManagerImpl`): connections opened for a burst of requests stayed for more than 30 minutes after it. Those above `sessionMinIdle` are now all closed after 5 idle minutes
  (`-Ds2.sftp.idleTimeoutMs`).
- SFTP (`S2SftpFileManagerImpl`): when the connection was lost while a new file was being sent, the incomplete file stayed on the server. It is now deleted over a new connection.
- SFTP (`S2SftpFileManagerImpl`): a download paused for more than a minute was cut off. It is now kept for 5 minutes (`-Ds2.sftp.downloadIdleTimeoutMs`).
- SFTP (`S2SftpFileManagerImpl`): a transfer still in progress was cut off after 2 hours. Only time without any progress counts now.
- `S2Util.appendJosa`, `formatMessage`: a particle written as a pair with a slash (`이/가`, `과/와`, `으로/로`) came out as the opposite form (책가, 부산로). A single particle (`으로`) was already right.
  `(이)랑`, `(으)로부터` and `(이)라고` are now also picked from a single particle, as `S2StringUtil` does on the server.

## [1.4.0] - 2026-12-31

It is used with s2-core 2.3.0.

### Added

- `FileManager.downloadRemoteFile(…, maxBytes)`: sets the largest size to accept. Use it when the address comes from a user.
- `S2WebPushSender.close()`: lets go of the HTTP client the sender made. Call it when a web application stops but the JVM keeps running (WAR redeployment); a Spring bean is closed automatically. An `HttpClient` you passed in is left open.
- `JschSessionFactory.discardSession(session)`: closes a session that stopped answering instead of returning it to the pool.
- `S2Util.confirm` `danger` option: for an action that cannot be undone (deleting), adds `s2-danger` to the ok button (the default CSS makes it red).
- `S2Util.alert`/`confirm` close motion: the window gets `.s2-closing` and is removed when the animation the stylesheet gives ends (at once if none; results and callbacks do not wait). The default CSS fades the scrim in and scales the box up slightly on open, and fades out on close (none with reduced motion).
- `S2Push.ensure`: permission dialog (only when needed, right after the click) → subscribe → `onSubscribe` (save on the server) → resulting state in one call. Turn on only for `'on'`; documents that a blocked permission cannot be asked again by the site.
- `S2Swipe.attach` `onDrag` (called on every move with the share of the width moved — while dragging, going back and sliding out; for moving another element, such as a tab indicator, with the finger)
  and the returned `restore()` (after a swipe, put the element back at once when the content changed in place, such as a swapped list), and `area` (take the gesture over a wider element than the one that moves, such as the tabs and the space below a list).
- `S2RateLimiter`: in-memory per-key request rate limiter (member id, IP, e-mail …) on Bucket4j token buckets (add `bucket4j_jdk17-core`) —
  several limits together (burst + sustained), lock-free per request, idle keys dropped and memory kept under `maxKeys` even when keys flood in, wait seconds for `Retry-After`.
- `S2Util.showToast` `type` option (`info` default, `success`, `warning`, `error`): adds `s2-toast--<type>` unless `info` (the default CSS colors the left bar); `warning`/`error` toasts interrupt screen readers (`role="alert"`), others use `role="status"`.
- `S2Util.showToast` `title: false` (a plain one-line toast without a title, `s2-toast--plain`) and `replace` option (hide the toasts already shown first, so they do not stack in the same place; also in `toastDefaults`). A toast now pauses while the pointer is over it or focus is inside, and resumes with the remaining time (at least 1.5 seconds).
- `S2StaticResourcesConfiguration` + `S2StaticResources`: in Spring MVC applications, serves the s2-kit and s2-util browser files under a content-fingerprinted path (`/s2-kit/<fingerprint>/…`) cached for a year (`immutable`) —
  the fingerprint is computed from the file contents at startup (no manual path changes), the old path stays with `no-cache`, an unknown fingerprint gets 404 with `no-store`, and local source builds or DevTools get `no-cache`.
  Spring Boot auto-configuration (`AutoConfiguration.imports`); `s2.kit.web.static.*` disables or tunes it. JS imports use a base path passed in a `<meta>` tag (README).
- `S2Totp`: TOTP (RFC 6238, HMAC-SHA1, 30 s, 6 digits) for two-factor authentication with authenticator apps — secret generation, code verification
  (one step of drift either way; returns the matched step so callers can reject a reused code), the `otpauth://` URI, and a server-rendered QR code SVG
  (the secret is never sent to an external QR service).
- `s2.swipe.js` (`S2Swipe`): swipe sideways to the next/previous item — the element follows the finger, slides out past a
  threshold (or on a flick) and springs back otherwise; ignores vertical scrolls, screen-edge starts (system back gesture), inputs,
  horizontally scrollable areas, open dialogs and text selection. Optional arrow keys. Optional `peek`: a preview of the
  next/previous item slides in beside the element while dragging (only `transform` changes per frame).
- `S2Keyset` + `S2KeysetPage`: keyset (seek) pagination for infinite scroll and next/previous navigation — builds the
  where condition (mixed asc/desc keys, previous direction too), order-by list and an opaque URL-safe cursor; rows added while scrolling
  don't shift later pages and deep pages stay fast.
- `s2.image.js` (`S2Image`): `isImage()` and `imageFiles()` recognise photos by extension when the phone sends no file type
  (Android "My Files" and similar). `shrink()` scales a photo down in the browser before upload (long side 2048 by default) and
  re-encodes it as JPEG, so a phone photo of several MB becomes a few hundred KB and formats the browser can read, such as HEIC,
  become JPEG. Formats it cannot read, GIFs and already small JPEG/PNG files are returned as they are. With `maxBytes`, a
  result larger than that is encoded again at quality 0.75 and 0.65 (match it to the byte limit of `sanitizeToFit` so the
  server does not compress it again).
- `S2S3FileManagerImpl` + `S2S3Options`: `FileManager` for AWS S3 and S3-compatible stores (Oracle Cloud Object Storage,
  Cloudflare R2, MinIO ...) — endpoint, region, bucket, keys, path-style and key prefix are the only settings. Same rules as the
  local and SFTP managers (no overwrite without `overwrite`, using a conditional write; names cannot leave `savePath`;
  `s2kit.file.notFound` for a missing object). The AWS SDK is an optional dependency (`software.amazon.awssdk:s3`,
  `url-connection-client`); without it the constructor names the dependency to add.
  Time limits are `connectTimeout`, `readTimeout` and `maxAttempts` (the SDK's 2 seconds, 30 seconds and 3 by default), with extra
  time for the size of an upload. Up to 50 idle connections per address are reused.
- `S2FileNotFoundException`: thrown by `FileManager.readFile` for a missing file (local, SFTP and S3 alike), so it can be told
  from a store that cannot be used. Code catching `S2RuntimeException` keeps working.
- `s2.push.js` (`S2Push`): Web Push for pages — `state()` tells `on`/`off`/`prompt`/`denied`/`needs-install` (iPhone
  not added to the home screen)/`unsupported`, `subscribe()` asks permission on click and replaces a subscription made
  with an old server key, `unsubscribe()`, `sync()` re-sends the subscription at most once per interval (default a
  day; at once when the endpoint or a given key changes) so the server can fix changed or lost subscriptions and drop
  devices not seen for long, `onMessage()` receives pushes forwarded to open pages. `s2.push.sw.js`: a classic script
  for the service worker (`importScripts`) that always shows the pushed JSON (`title`, `body`, `url`, `tag` …) as a
  notification, forwards it to open pages, and opens or focuses its url on click.
- `S2WebPush` + `S2WebPushSender`: Web Push sending with the JDK only — RFC 8291 `aes128gcm` payload encryption, RFC
  8292 VAPID (ES256), key generation and pair check, `decrypt` for tests playing the browser; the sender POSTs to the
  push service and answers `SENT`/`GONE` (404·410, drop the subscription)/`FAILED`.
- `s2.pwa.js` (`S2Pwa`): "add to home screen" — keeps the browser's `beforeinstallprompt` from page load so a button can
  open the install dialog later (`canInstall()`, `install()`, `onInstallable()`), `isStandalone()`.
- `s2.editor.js` + `css/s2.editor.css`: a rich-text editor on Tiptap 3 (MIT extensions only, bundled as
  `js/vendor/tiptap.bundle.js` and loaded on first use). Toolbar, form-field sync, a character counter (text over the
  limit is marked, not cut or blocked), and image upload by button, paste or drop through a callback (README).
- `tools/editor-bundle`: the bundle build fails on any ES2021+ syntax or API left (shared list `src/test/js/es-after-2020.mjs`,
  also used by the ES2020 test of all shipped JS) and runs the editor in Chromium 80 (`verify-legacy.mjs`). `update.sh <version|latest>` updates Tiptap
  and runs it all; the procedure is in `tools/editor-bundle/README.md`.
- `S2HtmlSanitizer` (jsoup): keeps only editor tags, safe links (`rel="nofollow noopener ugc"`) and images from given
  address prefixes; `toPlainText` for search and previews, and `countCharacters`, which counts as the editor does.
- `S2Canvas`: a drawing surface for server-made images such as link-preview cards — cover-fit photo, rounded boxes,
  word-wrapped text (Korean words kept whole) with an ellipsis, font loading from a shipped file, PNG output.
- `S2Util.copyText(text)`: copies to the clipboard (Clipboard API on secure origins, selection-based fallback
  elsewhere, e.g. plain http on an internal network) and resolves to whether it worked.
- `S2ImageUtil.reencodeToFit`: always re-encodes (dropping EXIF metadata such as GPS location) and shrinks to a limit.
- `S2ImageUtil.sanitizeToFit`: keeps no metadata like `reencodeToFit`, but a JPEG or PNG that is already small and upright
  is fully decoded as a check and then only stripped of EXIF, XMP, comments, text chunks and trailing data, leaving the
  image data untouched (lossless, so photos shrunk in the browser are not compressed twice). When it must re-encode, it
  writes JPEG unless the image has transparency, otherwise PNG. `sanitizeToFit(image, w, h, losslessMaxBytes)` also
  re-encodes a fitting file larger than that many bytes, and keeps the stripped original if re-encoding does not make it smaller.
  `sanitizeToFit(image, List.of(2048, 1440, 640), losslessMaxBytes)` makes several sizes (photo and thumbnails) while decoding it once.
- `S2ImageUtil.stripMetadata`: removes only the metadata of a JPEG or PNG without decoding it (about a millisecond), so an upload
  can be stored at once and its thumbnails made later. Returns `null` when that is not enough (it must be turned upright, is not a JPEG or
  PNG, or has an unexpected structure).
- `licenses/NOTICE` lists jsoup and the Tiptap bundle; the bundle's license texts are in `vendor/tiptap.bundle.LICENSES.txt`.

### Changed

- ⚠️ **`S2RestApiUtil` was rewritten on the JDK `HttpClient` and moved from the `spring` package to `support`.** The old methods
  (`callApi`, `createInputStreamResource`) are removed: they took Spring types, and on Spring 7 a call with headers failed with
  `IncompatibleClassChangeError`. Use `S2RestApiUtil.get(url)`/`post`/`put`/`patch`/`delete`/`request(method, url)` with `query`,
  `form`, `file`, `json`, `body`, `header`, `bearer`, then `send()`. Differences: 4xx and 5xx are returned instead of thrown,
  redirects are not followed, the timeout covers the whole call, the response size is limited (10 MB by default), and logs contain the host only.
  On Java 21+ the client runs on virtual threads (`S2ThreadUtil`). `S2RestApiUtil.shutdown()` releases the client when a WAR is redeployed.
- Spring SFTP (`SpringSftpConfig`) works from Spring 6.0. Before, the application failed to start with `NoSuchMethodError` on Spring Integration below 6.4 (Spring Boot 3.4).
  Below 6.4 the pool sends a request to idle sessions every minute instead of the SSH keep-alive check.
- `S2AnnotationResolver` no longer uses `@NonNull`/`@Nullable` of `org.springframework.lang`, which Spring 7 deprecated (same behavior).
- The Spring-dependent tests (static resources, annotation resolver, Spring SFTP), compiled against Spring 6.2, also run on Spring 6.0 and 7 (`spring60Test`, `spring7Test`, part of `check`).
- `S2SftpFileManagerImpl` (`JschSessionFactory`) authentication: with no private key path, or a key file that cannot be
  read as a key, it uses the password, and without one the keys in **ssh-agent** (`SSH_AUTH_SOCK`). The WARN about an
  unusable key file is logged only the first time and when the reason changes (not on every new connection). With none of them no
  connection is tried and the call fails at once with `JschSessionFactory.SshAgentUnavailableException` carrying the reason
  (no retries). A wrong key path used to fail the connection with no fallback (SFTP-GUIDE section 2).
- `s2.editor.js`: when none of the files picked with the photo button is an image, it reports it through `onError`
  (`labels.notImage`) instead of doing nothing. Images are recognised with `S2Image.isImage` (by extension when the type is missing).
- `S2Util.fetch` uses the `detail` of an RFC 9457 problem response (such as Spring `ProblemDetail`) as the error
  message when there is no `message`, instead of the whole JSON text.
- `S2SftpFileManagerImpl.readFile` reports a missing file as `s2kit.file.notFound` without an error log, like the S3
  implementation. It used to wrap it as `s2kit.file.downloadFailed` and log an ERROR with the stack trace, so callers
  that fall back to another file filled the log.
- The inside of `s2.util.js` is split into files under `js/s2.util/` (text, data, dialogs, validation). The import path and `S2Util` are unchanged. If you copy the file by hand, copy this folder too.

### Fixed

- ⚠️ `S2SftpFileManagerImpl` (JSch): `*` and `?` in a file name were read as wildcards, which **could read or delete another file** — they are now taken literally.
- `FileManager.downloadRemoteFile`: a download cut off midway was saved as if complete — it now fails when smaller than the size the server announced, and leaves no file.
- SFTP connection leaks (`JschSessionFactory`): sessions returned after the pool was rebuilt stayed open; overload alone rebuilt the pool and pushed connections over the limit; closing during a rebuild left the new pool behind.
- `S2SftpFileManagerImpl`: a session whose server stopped answering went back to the pool, so later requests kept failing — it is now dropped and a new one opened. After a server restart it no longer reconnects every stale session. An existing file is reported as a plain `S2FileExistsException`, like the other managers. The folder memory no longer grows without limit.
- `SpringSftpFileManagerImpl`: each closed session received from the pool took one of its places for good.
- `FileManager.writeFile`: the given stream was not closed when the path was invalid or no session was available, and `writeFile(Path, …)` left the local file open on such a failure.
- `S2AnnotationResolver`: searching without a base class (`Object`) kept the old application in memory on every redeployment. Classes without the annotation are no longer loaded.
- `S2FileUtil.zipFiles`: a failure left the remaining input streams open. The documentation said the output stream is not closed; it now matches the behavior (it is closed), also for `zipDirectory`.
- `S2StreamUtil.closeStream`: exceptions other than `IOException` are also only logged — they used to skip the cleanup that follows and could leave temporary files.
- `S2FileUtil.detectExtension`: a ZIP in memory is judged by its directory only (it was fully inflated, so a small zip bomb used a lot of CPU). Word and Excel 97-2003 files whose text contains "FileHeader" or "Book" are no longer misjudged.
- `S2MarkupUtil.removeTagContent`: removing an element without a closing tag, such as `img` or `br`, also removed everything after it.
- `S2QueryStringUtil.getQueryStringParameter`/`queryStringFromEntries`: a `?` inside a value was read as the start of the query (`a=1&b=why?`).
- `S2ServletUtil.getApplicationRootPath`: a path with spaces or non-ASCII letters came back percent-encoded. `S2PaginationInfo.getTotalPageCount`: gave 0 for no records with one record per page; it is now 1 as in other cases.
- `S2Util.fetch`: an error in the `success` callback was reported as a failed request and called `fail` (it is now logged to the console and only rejects the promise); a JSON string parameter was split into characters; a `false` or `0` response became `undefined`; the loading indicator stayed when the `fail` callback threw.
- `initializeS2DomEvents`: reusing the same `XMLHttpRequest` stacked up listeners.
- `S2Swipe`: `destroy()` during the slide-out still called `onSwipe`. `S2Editor`: an image upload or link prompt that ended after `destroy()` caused errors, and the uploading mark disappeared early when uploads overlapped.
- `S2Util.validate`: messages for a field without a `title` contained `[null]`. `replaceChildren` inserted text nodes as `[object Text]`. The fallback of `copyText` also works inside an open dialog.
- `S2ImageUtil` (including `scaleToFit`) and `S2PdfUtil.shrinkPdfImages`: strokes of text and thin lines partly disappeared from shrunk images; `resizeToFit`, `reencodeToFit` and `sanitizeToFit` could return an image one pixel too small (2048×1366 fitted to 1440 became 1439 wide).
- `S2ImageUtil.sanitizeToFit`: an image with an alpha channel but no transparent pixel was saved as PNG instead of JPEG, which made the file much larger (a 3000×2000 photo fitted to 2048: 4.1 MB → 214 KB).
- `S2ImageUtil.sanitizeToFit`: the colors of a JPEG stored as RGB (marked by an Adobe color transform) changed; that marker is now kept. For rare JPEGs whose color format was only known from their EXIF data, Java misread the colors of the cleaned file, so a JFIF marker now takes the place of the EXIF data.
- Gray images became brighter (128 turned into 188) when put into a PDF with `S2PdfUtil`, and when `S2ImageUtil` shrank a gray PNG with transparency or saved it as JPEG. Images with only two colors, such as a red stamp, became black and white in a PDF.
- `S2PdfUtil.shrinkPdfImages`: the colors of a JPEG with an embedded color profile changed. Pictures that contain only grays are now stored as gray, which makes them smaller.
- Performance: `S2PdfUtil` reads images to merge one at a time and each PDF to merge only once. `S2ImageUtil` shrinks JPEG and PNG line by line while reading, so a large photo never needs its full size in memory (`S2PdfUtil.shrinkPdfImages` does the same). `S2S3FileManagerImpl.writeFile(Path, …)` skips the temporary file. `S2CollectionUtil.listSort` reads each sort value once, `S2MarkupUtil.removeIncompleteTag` makes a single pass, and `S2Util.fetch` parses JSON once.
- Performance: `S2PdfUtil.shrinkPdfImages` recognizes most pictures that would not get smaller (lossless text, tables and screenshots, JPEGs saved at low quality) without
  converting them, and leaves them as they are — a JPEG from its header alone, a lossless picture by trying about a tenth of it. `renderImageToPdfFile(…, dpi)` places a JPEG that would only grow as it is.
- When a web application was redeployed without restarting the JVM (a WAR on Tomcat), the threads of the SFTP transfer watchdog (`S2TransferWatchdog`) and of the upload retries (`S2UploadQueue`) kept the old application in memory. They now end by themselves after 10 idle seconds. If you use SFTP, also call `S2ThreadUtil.shutdownCommonExecutor()` from s2-core as the application stops.
- `S2FileUtil.move(…, overwrite=false)` overwrote an existing file on Linux — it now throws `FileAlreadyExistsException`.
- `S2FileUtil.copy`/`move`: copying a directory into itself created folders endlessly (now an exception), and a file replaced an empty directory of the same name (now `FileAlreadyExistsException`).
- `S2FileManagerImpl` overwrite: a failure while saving left the existing file partially written — the data is now written to a temporary file that then replaces the target.
- `S2UploadQueue`: an `Error` during the transfer (such as a missing optional library) left the future unfinished and its place in the queue taken.
- `S2ServletUtil.getClientIp(request, trustedProxies)`: with several `X-Forwarded-For` lines only the first was read, so a client could fake its IP address.
- `S2Date.diff(…, 'month', true)`: the fractional month was off by up to a month and could have the wrong sign (Jan 15 → Feb 10 gave -0.18, now 0.84).
- `S2FileUtil.streamToFile`: a failure while saving also deleted the existing file it was overwriting — the content is now written first and then swapped in. Temporary files of `streamToTempFile` stay readable by the owner only.
- `S2FileUtil.unzipFiles`/`detectExtension`: ZIP files with CP949 entry names (Korean names made on Windows) could not be read.
- `S2FileUtil.joinPaths`: a single argument got its query twice, and `file:/home/x` lost its first folder. `resolveRemoteWithin`: a base above the root now gives `S2RuntimeException` instead of `NullPointerException`.
- `S2RestApiUtil.callApi`: an already encoded URL (`%20` ...) was encoded again, and braces in the URL were read as template variables and failed.
- `S2QueryStringUtil.queryStringFromEntries`/`S2Util.jsonToQueryString`: a path containing `=` (`/list;jsessionid=1`, `/tag/a=b`) was read as a query.
- `S2ImageUtil.convertImage`: the source format was written first even when a target was given, so `.jfif` could not be converted; 16-bit gray images could not be saved as JPEG.
- `S2PdfUtil.pdfToImage`: very large pages ran out of memory — the resolution is lowered to stay within 100 million pixels (WARN log).
- `S2Canvas.drawCover`: the size is checked before decoding (a small file could use hundreds of MB).
- `S2ImageUtil`, `S2PdfUtil`, `S2Canvas`: a single TIFF or BMP of about a hundred bytes could use up the server's memory. Files that need absurdly more memory or time than their image size are now refused as unreadable before decoding —
  a TIFF with tiles or an embedded JPEG much larger than the image, a BMP holding a JPEG or PNG, and so on. Ordinary scans and photos are read as before. A TIFF without an image size, with 17–31 or 33–63 bits per sample, or needing more than 800 MB (32 bytes per pixel) is refused too.
- `S2ImageUtil`, `S2PdfUtil`, `S2Canvas`: a 1 KB JPEG made of repeated empty scans could hold a CPU for about 15 seconds, longer with more scans. A JPEG with more than 100 scans, or more than 2 billion pixels × scans, is now refused before decoding —
  an ordinary progressive JPEG has 10 scans, 18 at most. The same goes for a JPEG inside a TIFF. When the images of a PDF are shrunk (`shrinkPdfImages`), such a JPEG is left as it is; when a page is turned into an image (`pdfToImage`), such a JPEG and pictures claiming a huge size are left out.
- Damaged images could end with a raw exception such as an array index error; they now end with the "unreadable image" error.
- `S2HtmlSanitizer`: removes image addresses that start with an allowed prefix but resolve elsewhere (`/files/../`, `/\evil.com`, addresses with tabs or line breaks).
- `S2Util.fetch`: POST/PUT/PATCH parameters given as a query string are sent as a form (as JSON when `dataType` is `JSON`) instead of `text/plain`; parameters go before the hash of the URL; no more warning about `headers` that were not given.
- `S2Util.fetch` new option `ignoreStatus`: does not treat a response as failed when its `status` is business data (`{ status: 'ACTIVE' }`). The default is unchanged. `ignoreStatus` is now a reserved name and is not sent as data.
- `S2Util.jsonToFormData`: leaves out `null`/`undefined` instead of sending them as text. `formDataToJson`: an empty first value of a repeated name was lost.
- `S2Util.createNodeFragment` (`thead`, `tfoot`, `caption`, `col`), `options` (value 0), `comma` (commas in decimals, `null`), `validate` (error with a regular expression `mask`; `length`/`minlength` on an empty optional field) fixed.
- `S2Date.diff(…, 'year', true)`: dropped the part below a month.
- `S2SftpFileManagerImpl`: when a folder it had created was removed on the server, uploads failed for up to five minutes — the folder is created again and the file sent.
- `SpringSftpFileManagerImpl`: a healthy transfer longer than 35 minutes was cut off as an abandoned session (the time now counts from the last progress). `readFile` reports a missing file as `s2kit.file.notFound` without an error log, like the JSch and S3 managers.
- `S2WebPushSender`: made with the default constructor, it only sends to known browser push services (so a made-up endpoint cannot reach the internal network). Added `isKnownPushService(endpoint)` for checking a subscription when saving it.
- `S2HashUtil.hash`/`S2EncryptionUtil.encrypt(…, password)`: PBKDF2 iterations raised to the 600,000 OWASP recommends (310,000 and 65,536 before). Existing values still verify and decrypt, and `needsRehash` returns `true` for older hashes.
- `S2Date`: a number given as text, as in `add('1', 'day')`, gave a wrong date. `S2Date(null)` is now an invalid date instead of 1970-01-01 (`S2Date()` still means now).
- `S2Util.queryStringToJson`: only the last value of a repeated key was kept — values are now collected in an array, like `formDataToJson`.
- `S2Canvas.drawCover(byte[], …)`: phone photos are turned upright per their EXIF orientation.
- `s2.util.css`, `s2.loading.css`: alerts, confirms and toasts were hidden behind a visible loading overlay — the order is now loading 2147482000 (was 7777777) < dialogs 2147483000 < toasts 2147483100. To change them, set `--s2-z-modal`, `--s2-z-loading`, `--s2-z-dialog` or `--s2-z-toast`. Modals stay at 3000; the new `zIndex` option of `S2Util.showModal` raises a single one.
- `S2Util.alert`, `confirm`: with a modal `<dialog>` open they were hidden behind it and could not be clicked, yet Enter was taken as "OK" — they now open inside the dialog and move to `body` if it closes or is removed. A confirm removed by the page no longer takes Enter either.
- `showS2Loading` (also used by `S2Util.fetch`): it could not cover an open modal `<dialog>`, so its buttons could be pressed again during a request — loading now opens inside the dialog and follows dialogs as they open and close.
- `S2Util.confirm`: Enter with the cancel button focused was taken as "OK". In `alert` and `confirm`, Tab moved on to the covered page behind, and `await` never finished if the page removed the window (`confirm` now gives `false`).
- Covered buttons could still be pressed with the keyboard (Enter, Space) while loading was shown; typing is not blocked. With "reduce motion" on, the loading shapes no longer move.
- `S2Swipe`: arrow keys and the trackpad still moved the page behind an open `S2Util.alert`, `confirm` or `showModal` window (only `<dialog>` was checked).
- Two gaps at the oldest supported browsers: `destroy()` of `S2Editor` threw on Chrome 80-85, Safari 13.1 and Firefox 74-77, and confirm and editor toolbar buttons touched each other on Chrome 80-83 and Safari 14.0 or older.
- `s2.util.css`: the alert and confirm box still popped in with "reduce motion" on; dialogs and toasts ran off a narrow screen with enlarged text.
- `S2PdfUtil.PageNumber`: styling only a part (current page, total pages, …) ignored `of(format)`, replaced `thickness` with the default bold width, and ignored a part's font file when the common font was a `PDFont`. `bold(false)` called after `thickness` now turns the stroke off.

### Removed

- `S2Util.subscribeServiceWorker` and `S2Util.receiveServiceWorkerEvents` (fixed addresses of one project, daily re-subscribe, toast from
  service worker messages; `initializeS2DomEvents` no longer calls the latter) — use `S2Push` and `s2.push.sw.js`.

## [1.3.0]

### ⚠️ Compatibility

- ⚠️ **Exception messages are English** (log messages follow the JVM locale, as in s2-util). Check exception types such
  as `S2FileExistsException` instead of comparing messages.
- ⚠️ **SFTP pool defaults are smaller** (max 64 connections instead of 128, 8 kept open instead of 16), and the Spring
  version gives each pooled session its own SSH connection instead of sharing one. Larger servers set the values
  (`SFTP-GUIDE.md`).
- ⚠️ **JS behavior fixes may change results**: `S2Util.jsonToQueryString` now encodes values and keeps `0`/`false`,
  `queryStringToJson` decodes, `S2Date` clamps month arithmetic to the month end and parses a missing day as 1, and
  `validate` `minValue` handles `0`, negatives and empty values. The scripts require ES2020 browsers (README).
- ⚠️ **`S2PdfUtil.stamp` uses the default font and throws** for text the font cannot draw and for unreadable images,
  instead of leaving them out silently.

### Added

- User-facing messages in the request's language (English and Korean) for failures a user may see: existing files,
  missing files, failed transfers, busy file server, full or closed upload queue, too-large uploads, short disk space,
  unreadable or too-large images, password-protected or restricted PDFs. They use s2-util `S2Localizable`
  (`S2Localizable.localizedMessageOrDefault(e, locale)`); exception messages stay English. New types keep the old ones:
  `S2UploadRejectedException` is a `RejectedExecutionException`, `S2LocalizedIOException` an `IOException`.
- `SpringSftpFileManagerImpl` closes a download stream left unread for `sftp.download-idle-timeout-millis` (60s by
  default) and returns its session, as `S2SftpFileManagerImpl` does; before, a stream the caller forgot to close held its
  session for 35 minutes.
- JS: `S2Util.loginUrl` (where a 401 response leads, `/login` by default), `S2Util.byteCharset` and the `byteCharset`
  attribute for `maxByte` (`EUC-KR` by default, `UTF-8` counts Korean as 3 bytes), and `S2Util.byteLength` /
  `truncateBytes`.
- JS tests in `src/test/js`, run with `node --test` by `./gradlew check` (skipped with a warning when node 18+ is
  missing, required on CI); one of them keeps the scripts within ES2020. The README lists the supported browsers.
- `S2UploadQueue`: uploads through any `FileManager` in the background with a fixed number of parallel transfers. It
  saves the data to a temporary file and returns a `CompletableFuture` at once, rejects new uploads when full instead of
  blocking, retries temporary failures with a growing random delay, and keeps free disk space for its temporary files.
- Resumable uploads: `FileManager.writeFile(Path, savePath, saveName, overwrite, resumeKey)` writes to a hidden
  `.<name>.<key>.s2part` and renames it when complete; called again with the same key after a failure, the SFTP managers
  send only the rest. `discardPartial` deletes the partial file. `S2UploadQueue` retries this way, so a 300MB upload that
  broke at 250MB sends the last 50MB. Other managers just write the file.
- `SFTP-GUIDE.md`: what each SFTP setting does, which to adjust for which symptom, and starting points by server size.
- `S2FileExistsException` (a `S2RuntimeException`): thrown by every `FileManager.writeFile` when the file exists and
  overwriting was not asked for.

### Changed

- ⚠️ Exception messages are now English, as in s2-util (for example `File already exists: ...` instead of
  `이미 존재하는 파일입니다: ...`). Code that compares messages should check the exception type instead
  (`S2FileExistsException`). Log messages are written in Korean when the JVM's default locale is Korean and in English
  otherwise (`S2Util.isKorean()`), also as in s2-util.
- JS: removed the global click handler of `initializeS2DomEvents`; it called `preventDefault()` after the click had
  been handled, so it never had an effect.
- ⚠️ SFTP pool defaults now suit a typical file server (4 vCPU / 8GB / 1Gbps, 2 app servers, OpenSSH defaults): at most
  64 connections instead of 128 and 8 kept open instead of 16 (`S2SftpFileManagerImpl`); Spring `sftp.pool.max-total` 64
  (was 128), `min-idle` 8, `max-idle` 32 unchanged. Set them for other servers (see `SFTP-GUIDE.md`).

### Fixed

- `s2.date.js` (and `s2.util.js`, which imports it) did not load on Safari 13.1: `S2Date` declared class fields, an
  ES2022 feature. They are now set in the constructor, and the ES2020 test also rejects class fields.
- `S2Util.alert`/`confirm` stacked on top of each other: Enter and Escape closed the one underneath first; only the top
  one answers now.
- `S2Util.validate` `minValue` skipped `0`, read `-5` as `5`, flagged empty optional fields and let non-numbers pass.
- ⚠️ `S2Util.jsonToQueryString` (used by `S2Util.fetch` GET requests and `downloadFile`) did not encode keys and values:
  `A&B` split into another parameter, `#` cut the URL and `+` became a space. Values are now encoded, `0` and `false`
  are kept, values containing `=` in the given URL survive, and a `#hash` stays at the end. `queryStringToJson` now
  decodes, accepts a leading `?` and splits at the first `=`.
- ⚠️ `S2Date.add`/`subtract` with months or years ran past the month end (`2025-03-31` minus a month gave `2025-03-03`,
  `2025-01-31` plus a month `2025-03-03`); the day is now clamped to the month's last day, as in dayjs. `diff` in months
  and years follows. Parsing a date without a day (`YYYYMM`) used today's day, so `202502` was invalid on the 29th–31st
  (and `S2Util.validate` rejected it); a missing day is now 1, and a missing month 1 when a year is given.
- `S2Util.fetch` saved Korean file names from s2-kit servers as underscores: it read the ASCII `filename=` before
  `filename*=UTF-8''`. New `S2Util.getContentDispositionFilename` reads `filename*` first.
- `initializeS2DomEvents` threw on pages with `[sort-nm]` table headers (`querySelector('> ...')` is not a valid
  selector), stopping the rest of the setup.
- `S2Util.goPage`/`prepareActionForm` dropped `0` and `false` values, lost parameters named like form properties
  (`action`, `name`, `target`, `id`) and failed with a parameter named `submit`.
- `S2Util.template` replaced placeholders key by key, so a value containing `{{-otherKey}}` received another field's
  unescaped value; all placeholders are now replaced in one pass.
- `S2Util.showModal` could reuse an open modal's id after an earlier modal was closed; toasts stayed on screen when no
  `transitionend` arrived; the cookie fallback of `getLocalStorage` returned encoded values; `validate` repeated one
  message per checkbox and rejected e-mail domains longer than three letters and `name+tag` addresses.
- `showS2Loading` changed the first `.progress-bar` on the page (a Bootstrap one, for example) and showed an empty bar
  without Bootstrap; `S2DropZone.disable()` let the browser open a dropped file and leave the page.
- ⚠️ `S2PdfUtil.stamp` (and `addPageNumbers`) ignored the default font: text, page numbers and prefixes were drawn with
  Helvetica unless each element named a font, so Korean text was left out silently (the whole line, Latin letters
  included) even with `setDefaultFont` or an installed Korean font. They now use the default font, and text that the
  font cannot draw fails with an `IOException` instead of being dropped.
- ⚠️ `S2PdfUtil.stamp` dropped an image or QR stamp it could not read and logged it; it now throws an `IOException`,
  like the watermark.
- `S2PdfUtil.Text.repeat` with a tiny gap (below about 0.00001pt) never finished; gaps are now at least 1pt.
- `S2FileUtil.copy` and `move` failed with `NoSuchFileException` whenever the target did not exist yet (copying or moving
  to a new path).
- `S2TypeUtil.compare` rejected values whose `Comparable` comes from a superclass, such as enums and `java.sql.Timestamp`.
- `S2TypeUtil.createInstance` failed when the thread's context class loader cannot see the class; it now uses the given
  class.
- SFTP `writeFile` (`S2SftpFileManagerImpl`, `SpringSftpFileManagerImpl`) failed when `saveName` had sub folders
  (`a/b.txt`): only `savePath` was created. With a relative `savePath`, folders were created under `/` instead of the
  login directory. Both now create the target file's folder.
- SFTP `writeFile` left a partial file when a new upload failed midway, so the retry was refused as an existing file;
  the partial file is now removed, as in the local manager.
- `S2SftpFileManagerImpl` could return a session to the pool twice when the idle timer and the caller closed a download
  stream at the same time, putting a session another thread was using back into the pool.
- `JschSessionFactory` ignored its connect timeout and keep-alive settings (JSch reads those keys only from an OpenSSH
  config file), so a connect to an unresponsive host could wait forever; they now take effect. Resetting the pool also
  refilled only one session instead of the minimum idle count.
- ⚠️ `SpringSftpConfig` used a shared session: every pooled `SftpSession` wrapped the same SFTP client, so all transfers
  went through one channel and a dropped connection failed them all at once. Each pooled session now has its own SSH
  connection. It also sets a connect/auth timeout (`sftp.timeout-millis`, 30s) and keep-alive checks that drop dead
  connections, and `sftp.pool.max-wait-millis` replaces the fixed 10s wait.
- ⚠️ `JschSessionFactory` rebuilt the whole pool when a borrow timed out because every session was busy, so under load it
  opened another `sessionMaxTotal` connections while the old ones were still in use. A busy pool now makes callers wait and
  then fail; the pool is rebuilt only when it fails with sessions to spare. After `close()` calls fail at once instead of
  reopening the pool, and an interrupt while waiting is no longer swallowed.
- Both SFTP managers open at most 4 new connections at once (`S2SftpFileManagerImpl` constructor argument
  `maxConcurrentConnects` or `-Ds2.sftp.maxConcurrentConnects`, Spring `sftp.pool.max-concurrent-connects`), so a burst of requests or a cold start stays below OpenSSH's `MaxStartups`, and
  retries wait a random 0.5–1.5s instead of all at once.
- Parallel SFTP uploads into a new folder failed when two requests created it at the same time.
- `S2SftpFileManagerImpl` no longer starts a `Timer` thread for every upload and download; one shared watchdog checks them.
- Both SFTP managers open the minimum idle sessions in the background right after creation instead of about a minute later.
- `S2RestApiUtil.callApi` GET left `+` unencoded in query values, so the server read it as a space (`a+b` → `a b`);
  values are now fully encoded.
- `S2PaginationTag` rendered no page numbers when `pageNo` was past the last page (for example after rows were deleted);
  it now shows the page list holding the last page. `S2PaginationInfo` read the total count column as `int` (counts
  above `Integer.MAX_VALUE` became 0) and `getRemainRecordCount` overflowed for large page numbers.
- `S2AnnotationResolver.resolveValue(clazz, type)` and `resolveValue(clazz, type, String.class)` shared one cache, so
  whichever ran first decided the other's result for a non-String value (`null` or `"3"`).
- `S2FileUtil.getExtension(name, true)` and `S2ServletUtil.isMobile` lower-cased with the default locale (Turkish: `GIF`
  became `gıf`).
- `S2ServletUtil.getValueAll` skipped an object the second time it appeared (for example the same map twice in a list);
  only real cycles are skipped now.
- `S2FileUtil.detectExtension` took any zip with `word/`, `xl/`, `ppt/` or `version.xml` anywhere in an entry path (for
  example `keyword/a.txt`) for an Office or HWPX file; only root entries count now.

### Dependencies

- `s2-core` 2.1.0 → 2.2.0 (required: user-facing messages use `S2Localizable`, new in 2.2.0, and `S2UploadQueue`
  relies on `S2ThreadUtil.newExecutor` limiting virtual threads, fixed in 2.2.0).
- Apache PDFBox 3.0.4 → 3.0.8 (security and bug-fix patches), AspectJ Weaver 1.9.25.1 → 1.9.27, lz4-java 1.12.0 → 1.12.1,
  Caffeine 3.2.3 → 3.3.1, jackson-databind 3.0.3 → 3.2.4. Applications using `S2PdfUtil` should use PDFBox 3.0.8 (any 3.0.x
  still works).
- Build: s2-build-support 1.0.0 → 1.0.1. The README now points to `s2-validator-plugin` 2.2.0.

## [1.2.0]

### ⚠️ Compatibility

- ⚠️ **`S2PdfUtil` is back in `s2-kit` as a PDF post-processing utility.** It stamps text, page numbers, images, QR codes
  and watermarks (`stamp`, `StampOptions`, `PageSelector`), adds page numbers (`addPageNumbers`), merges PDFs and images
  (`mergePdfs`, `mergePdfFiles`, `mergePdfPaths`, `mergeImagesToPdf`, `mergeImageFiles`, `mergeImagePaths`), adds a
  per-document bookmark (`addBookmark`), counts pages and renders pages to images. It uses Apache PDFBox only and runs
  no external program, so it works on PDFs made by any tool.
- ⚠️ **Apache PDFBox is an optional dependency.** Add `org.apache.pdfbox:pdfbox:3.0.4` to use `S2PdfUtil`; a missing
  dependency is reported on first use.
- ⚠️ **Document conversion is no longer part of this project.** Converting HTML, text, SVG, Markdown, Office and Hangul
  documents and URLs to PDF and merging them (`PdfSource`, `MergeOptions`, `merge`, `prepare`, the conversion cache),
  `S2OfficeConverter`, `S2MarkdownUtil`, the web PDF viewer and the converter setup scripts were removed. The
  `s2-kit-pdf` module is discontinued; its last published version (1.1.0) stays on Maven Central but receives no updates.

### Added

- Multi-line stamp text alignment: `Text`/`PageNumber` `.multiLineTextAlign(TextAlign.LEFT | CENTER | RIGHT)` aligns each
  line against the longest one, also on rotated text.

## [1.1.0]

### 📑 Module Extraction

- PDF and document conversion (`S2PdfUtil`, `S2OfficeConverter`, `S2MarkdownUtil`), the web PDF viewer and the converter
  setup scripts moved out of the root `s2-kit` JAR into a separate module, `s2-kit-pdf`. The root JAR no longer depends
  on PDFBox, OpenHTMLtoPDF or CommonMark. (Discontinued later; see 1.2.0.)

## [1.0.0] - 2026-10-02

The successor of `s2-support` 1.1.5 and the first release under the name `s2-kit`. Changes are against 1.1.5 and break
compatibility, so check the ⚠️ items before upgrading. See "Moving from s2-support" in the README.

### ⚠️ Compatibility

- ⚠️ **Renamed to `s2-kit`.**
  - Coordinates: `io.github.devers2.internal:s2-support` → `io.github.devers2.internal:s2-kit` (same group).
  - Packages: `io.github.devers2.s2util.{support,file,pagination,spring,model}` → `io.github.devers2.s2kit.{...}`.
    The `s2-core` packages (`io.github.devers2.s2util.core`, `.json`, `.log`, ...) are unchanged.
  - Front-end resource paths: `/s2-util/js/`, `/s2-util/css/` → `/s2-kit/js/`, `/s2-kit/css/`. File names (`s2.util.js`, ...),
    the JS API (`S2Util`, ...) and the JSP tag URIs are unchanged. `s2.validator.js` belongs to `s2-validator` and stays under
    `/s2-util/js/`.
  - Repository: `https://github.com/devers2/s2-kit` (the old address redirects).
- **Requires `s2-core` 2.0.0.** `S2JsonUtil` was removed from `s2-support`; use `io.github.devers2.s2util.json.S2JsonUtil`
  in `s2-core`.
- ⚠️ **SFTP (`S2SftpFileManagerImpl`, `JschSessionFactory`) verifies the server host key by default.** The key is checked
  against `~/.ssh/known_hosts`, or the file given as `knownHostsPath`; a server whose key is not listed is refused.
  Register the key (`ssh-keyscan -p 22 host >> known_hosts`) or, only on a trusted network, pass
  `allowUnknownHosts = true`. Previously `StrictHostKeyChecking=no` was hard-coded (open to man-in-the-middle attacks).
- ⚠️ **`s2.util.js` escapes by default.**
  - `S2Util.template`: `{{=key}}` now inserts the HTML-escaped value. Use `{{-key}}` for trusted HTML.
  - `S2Util.alert`, `confirm`, `showToast`: a string message is shown as text (`\n` becomes a line break). Pass a DOM
    node for HTML. The toast and modal titles are text.
  - `S2Util.pagination` throws when `jsFunction` is not a function name.
- ⚠️ **Failures are no longer hidden.** These methods used to return `null`, `""`, `-1` or their input on failure and
  now throw (with the cause attached):
  - `S2EncryptionUtil.decrypt` threw nothing and returned the ciphertext on a wrong password; it now throws
    `GeneralSecurityException` (`AEADBadTagException` for a wrong password or tampered data). `encrypt`/`decrypt` declare
    `GeneralSecurityException`.
  - `S2StreamUtil.streamToByteArray` (over 50MB or on I/O errors), `convertStreamToString`.
  - `S2HashUtil.generateSHA256/512/512To256`, `generateXXHash64`: `null` input throws `NullPointerException`; an empty or
    blank string is hashed (it used to return `""`); a missing file throws.
  - `S2ImageUtil.convertImage`, `imageResize`, `convertImageExtension`, `encodeImageToBase64`.
  - `S2QueryStringUtil`: malformed percent-encoding throws `IllegalArgumentException`.
  - `S2FileUtil.deleteTemporaryFilesOlderThan` requires a prefix (the system temp directory is shared with other programs).
  - `S2FileUtil` file operations: `streamToFile`, `streamToTempFile` (were `-1`/`null`; a failed write now also removes
    its partial file), `processStreamWithTempFile` (called the processor with `null`), `makeDirectory` (now `true` when
    created, `false` when it already existed), `delete` (`true` when deleted, `false` when absent; a path that cannot be
    deleted throws after the rest is removed), `getSize`, `fileToReader`/`fileToInputStream` (blank paths). Cleanup in
    `finally` blocks and cleaners uses the new `deleteQuietly`, which logs instead of throwing.
  - `S2PdfUtil`: Korean (CJK) text with no Korean font available throws instead of printing `#` (install a Korean
    font or call `setDefaultFont`); a missing font resource throws; `addPageNumbers` throws instead of returning `null`.
  - `FileManager.downloadRemoteFile` without a file manager follows the `writeFile` rule and does not overwrite.
- **New encryption and password hash formats** (`s2v2:` prefix). `S2EncryptionUtil` uses AES-256-GCM, so a wrong password
  or modified data always fails; `S2HashUtil.hash` uses 310,000 PBKDF2 iterations and stores the count. Values written by
  1.x (no prefix) are still decrypted and verified; `S2EncryptionUtil.isLegacyFormat` and `S2HashUtil.needsRehash` tell
  when to re-save them.
- **`S2AutoConfiguration` was removed** with `META-INF/spring.factories` and the `AutoConfiguration.imports` entry. It only
  created a logger; nothing needs to be configured.
- ⚠️ **`S2ServletUtil.getClientIp` / `getRealServerName` no longer trust request headers.** They return
  `request.getRemoteAddr()` / `request.getServerName()`, which a client cannot forge. Behind a reverse proxy, let the
  container apply the forwarded headers (Spring Boot `server.forward-headers-strategy=native`, Tomcat `RemoteIpValve`), or
  use the new overloads that take the trusted proxy addresses (`getClientIp(request, Set.of("10.0.0.5"))`), which read
  `X-Forwarded-For` from the right and skip only trusted hops.
- ⚠️ **`S2ServletUtil.getPrevServletPath` returns `""` for a Referer from another origin or context** (it was returned
  as is, an open redirect when used for redirects).
- ⚠️ **Errors instead of arbitrary results:** `S2AnnotationResolver.resolveType` throws `IllegalStateException` when
  several classes match (it picked the first); `S2TypeUtil.compare` throws `IllegalArgumentException` for values that
  cannot be compared (it returned 0, "equal"); `S2TypeUtil.castByName` throws `TypeMismatchException` explaining a class
  loader mismatch (the `ClassCastException` used to appear later in the caller); `S2CollectionUtil.listSort` throws for an
  `orderBy` other than ASC/DESC and always returns a new list; `S2LruMap.createSynchronizedLRUMap` rejects a capacity
  below 1.
- **`S2RestApiUtil.callApi` returns the response body as is** (unicode escapes used to be decoded, which broke JSON). POST
  sends `application/x-www-form-urlencoded` unless a parameter is a file (`Resource`, `byte[]`); a new overload takes
  request headers.
- `s2.util.js` `S2Util.validate(form)` is deprecated in favor of `S2Validator` in s2-validator.
- Compile-time Spring versions: Spring Framework 6.2.19, Spring Integration 6.5.10.
- ⚠️ **`FileManager.writeFile` no longer overwrites an existing file.** The local and Spring SFTP managers replaced it
  silently while the JSch SFTP manager refused it; all three now throw `S2RuntimeException` and leave the existing file
  unchanged. Pass `overwrite = true` to the new `writeFile(data, savePath, saveName, overwrite)` to replace it. Custom
  `FileManager` implementations implement that four-argument method (the three-argument one is a default method). The
  local manager creates the file atomically (`CREATE_NEW`), so concurrent writes of one name leave a single winner, and
  a failed write removes its partial file. Failures throw instead of returning `-1`.
- **jsch** moved to the maintained fork `com.github.mwiede:jsch` (same `com.jcraft.jsch` package; supports rsa-sha2 and
  current OpenSSH servers).

### Added

- Key-based encryption in `S2EncryptionUtil` for many values: `generateKey()`, `keyToBase64`/`keyFromBase64`,
  `encrypt(text, SecretKey)`/`decrypt(text, SecretKey)` (AES-256-GCM, `s2k1:<key name>:` prefix, under 1 ms per value;
  1,000 round trips take about 0.1 s). The key name is authenticated, and `KeyRing` rotates keys without downtime:
  it encrypts with a primary key, decrypts with the key named in the ciphertext, and `needsReencrypt`/`reencrypt` move
  old values to the primary key. The single-key API writes the name `default`, so its values keep working after a
  rotation. The password-based API stays deliberately slow (PBKDF2, about 70 ms per value) for occasional
  use with a password typed by a person. The two formats cannot be mixed; decrypting with the other API throws a message
  naming the right one.
- Document conversion and multi-source merge: `S2PdfUtil.merge`/`prepare` (HTML, text, SVG, Markdown, images, Office
  and Hangul documents through LibreOffice, and URLs, with bookmarks, page numbers, a conversion cache and concurrent
  conversion), `S2OfficeConverter` and `S2MarkdownUtil`. They moved to `s2-kit-pdf` in 1.1.0 and are no longer part of
  this project (see 1.2.0).
- `S2ImageUtil.resizeToFit(bytes, maxWidth, maxHeight)` (keeps the ratio, subsampled reading, EXIF orientation, the
  same array when nothing changes), `scaleToFit`, `exifOrientation`, `applyOrientation`, `JPEG_QUALITY`.
- `S2FileUtil` file types: `detectExtension(Path | byte[])` (from the content, for uploads stored without an
  extension), `getExtensionByHint(name, extension or MIME type)`, `getExtensionByMimeType(String)` and
  `getMimeTypeByExtension(extension or name)`. The MIME table gains png, docx, pptx, md, txt and the Hangul (hwp, hwpx)
  variants, and the existing `getExtensionByMimeType(Path)` and `getContentType(Path)` fall back to the content when
  the OS cannot tell (files without an extension).
- Watermarks: `Watermark.of(image)...` (then through `MergeOptions.watermark`, now `StampOptions.watermark`) stamps an image on every page. Size both sides (`size`),
  the width only (`width`, height in ratio) or the height only (`height`, width in ratio); position at the center or
  one of eight directions (`Position`); `offset(x, y)` moves inward from an anchored edge, or right/down on a centered
  axis; `opacity`. Lengths in points. The image is embedded once and shared by all pages, PNG transparency is kept,
  and page numbers are drawn above it. On rotated pages (`/Rotate` 90, 180, 270) it is placed on the page as shown,
  upright.
- `S2PdfUtil.setDefaultFont(Path)` / `setDefaultFont(Class, String)` / `resetDefaultFont()`; without a configured font an
  installed Korean TrueType font is used (`SYSTEM_FONT_CANDIDATES`: Malgun Gothic, NanumGothic, Noto Sans KR, ...).

### Security

- `S2FileUtil.unzipFiles` rejects entries that point outside the target directory (Zip Slip) and limits the number of
  entries and the extracted size (default 10,000 entries, 1 GiB; an overload takes custom limits).
- SFTP `writeFile`/`readFile`/`deleteFile` reject a `saveName` that leaves `savePath` (`../`, absolute paths).
- `S2SearchVO.getOrderByList()` keeps only identifiers (`COLUMN`, `ALIAS.COLUMN`); `getOrderByList(allowedColumns)`
  also checks an allow list. The result is safe for MyBatis `${column}`.
- `S2PaginationTag` escapes `jsParam` inside `onclick` and rejects a `jsFunction` that is not a function name.
- `FileManager.downloadRemoteFile` accepts only http/https (no `file:`/`jar:`), sets connect/read timeouts, fails on a
  non-2xx response, checks the local save path, and sends a single request (file information comes from the same
  response).

### Fixed

- `s2fn.tld` and `s2tag.tld` pointed at classes that do not exist, so the JSP functions and the pagination tag could
  not be used. They now point at `s2-core` and `S2PaginationTag`; `formatter` was removed (no such method) and
  `paginationRecordNo` maps to `S2PaginationInfo.getRecordNo`.
- `Content-Disposition` parsing (`S2ServletUtil.getFilenameFromHeader`, `S2RemoteFile`): `filename*` wins over
  `filename` (RFC 6266), `+` is not turned into a space, quotes are removed, and directory parts are dropped. The parser
  is public as `S2FileUtil.parseContentDispositionFilename`.
- `S2FileUtil.zipDirectory` closes the directory stream and always uses `/` in entry names; `unzipFiles` creates missing
  parent directories.
- `S2SearchVO`: page number, unit and size are at least 1, and `getFirstIndex` no longer overflows to a negative value.
- `S2StreamUtil.streamToByteArray(Reader)` corrupted characters outside the BMP (emoji) that crossed the 32K buffer boundary.
- `S2QueryStringUtil.queryStringFromEntries` keeps parameter order, repeated keys and `#fragment`, and no longer
  double-encodes keys of the existing query (`a%5B0%5D` became `a%255B0%255D`).
- `S2ImageUtil`: without a fixed ratio, only the side over its limit is reduced (a 400×100 image with max width 200 was
  left unchanged); images of `TYPE_CUSTOM` no longer fail; transparency is kept in PNG and flattened on white for JPG;
  resizing uses bicubic interpolation; images over 100 megapixels are refused before decoding; the source file is deleted
  right after the result is written instead of in a JVM shutdown hook added per call.
- Photo orientation: portrait phone photos (EXIF orientation) came out lying on their side in PDFs and in
  `S2ImageUtil` resize results. They are now upright; a JPEG kept at its size is not re-encoded but turned when drawn.
  `S2ImageUtil` writes JPEG at quality 0.9 instead of ImageIO's default 0.75.
- PDFs made with a font that maps control characters (U+0000 to U+001F) to its space glyph, such as NanumGothic, copied
  and searched spaces as U+0000. Control-character mappings are now removed when a font is loaded (it looks the same).
- Licenses: `licenses/NOTICE` pointed UUID Creator at jsoup's license file (`LICENSE-MIT`, Jonathan Hedley). Its own
  text (`LICENSE-UUID-CREATOR-MIT`, Fabio Lima) is now included, along with commonmark-java (`LICENSE-COMMONMARK-BSD`)
  and autolink-java (`LICENSE-AUTOLINK-MIT`). A lightweight build without `S2PdfUtil` failed to compile because its
  helpers (`S2HtmlResources` and others, which use jsoup) stayed; they are now part of the same feature.
- `S2FileUtil.deleteFilesOlderThan` no longer deletes directories when a prefix is given, and never deletes the start
  directory.
- `licenses/NOTICE` listed OpenHTMLtoPDF as "LGPL 2.1 / MPL 2.0"; it is LGPL 2.1 or later, and no dependency uses MPL
  2.0, so `LICENSE-MPL-2.0` was removed. The NOTICE also lists Spring Web, Spring Integration SFTP and JSR-305, marks
  compile-only and optional dependencies, and names the licenses bundled with the JSch fork (JZlib, jBCrypt).
- `README-LGPL-2.1-PDF.md` said OpenHTMLToPDF was included and offered its source code, while s2-support does not
  include it (`compileOnly`). It now states that the application adds it and what applies when the application
  redistributes it. A stray "All right reserved" line in `s2.dropzone.js` and a modal header logo that does not exist
  (`SEEK_logo.png`) in `s2.util.css` were removed.
- `S2SftpFileManagerImpl` implements `AutoCloseable`: `close()` shuts down its SSH session pool (there was no way to
  release the connections and pool threads). SFTP failures keep the cause and its message (for example "file already
  exists" or the rejected host key).
- `SpringSftpConfig` required `sftp.private-key-path` and ignored `sftp.password`; it now uses the private key when set
  and the password otherwise, and fails at startup when neither is set.
- Both SFTP managers are tested against an embedded SSH server (Apache MINA SSHD): transfers, rejection of unknown and
  changed host keys, `allowUnknownHosts`, and path containment.
- README examples used APIs that do not exist (`S2ContextUtil.getBean`, `S2PaginationInfo` setters). They were replaced,
  and a test compiles them.
- `S2AnnotationResolver` loads scanned classes without running static initializers, through the base class's class
  loader; its cache no longer keeps classes (and their class loader) alive after a DevTools restart; scanning a
  subpackage after its parent no longer returns the same class twice.
- `S2ServletUtil.getApplicationRootPath` no longer creates an HTTP session; `getValueAll` stops at cycles.
- `S2FileUtil.joinPaths` no longer modifies the caller's array; `getApplicationRootPath(Class)` works for a class in a
  jar (the jar's directory) instead of throwing `NullPointerException`.
- `S2TypeUtil.createInstance` finds constructors whose parameters accept subtypes and boxed values.
- `S2CollectionUtil.listSort` sorts `NaN` and infinity instead of failing.
- `S2MarkupUtil.removeTagContent` removes an unclosed tag to the end (`"<script>alert(1)"` used to survive). It is not
  an HTML sanitizer.
- `s2.util.js` `S2Util.options` put HTML-escaped text into option values and labels (`A&B` became `A&amp;B`).
- `S2PdfUtil` images: WebP was documented but unsupported; it works when `com.twelvemonkeys.imageio:imageio-webp` is on
  the classpath, and the error says so otherwise. Images are decoded once (JPEG is embedded as is), and images over
  100 megapixels are refused before decoding. HTML is rendered straight to a file instead of a byte array; HTML/text/SVG
  streams, stream images and URL downloads are limited (URL: `Content-Length` checked first).
- `S2PdfUtil.addPageNumbers` returned `null` on errors and when the page count was too large; it now throws. The page
  number is centered by its width.
- `S2PdfUtil` no longer calls `deleteOnExit` for every temporary file (the JVM kept every path until shutdown).
