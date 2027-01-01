package io.github.devers2.s2kit.file;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import io.github.devers2.s2util.exception.S2RuntimeException;
import io.github.devers2.s2kit.file.impl.S2SftpFileManagerImpl;
import io.github.devers2.s2kit.file.impl.spring.SpringSftpConfig;
import io.github.devers2.s2kit.file.impl.spring.SpringSftpFileManagerImpl;

/**
 * Both SFTP file managers against a real SSH server (Apache MINA SSHD, embedded): host key verification, transfers and
 * path containment.
 *
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 두 SFTP 파일 관리자를 실제 SSH 서버(내장 Apache MINA SSHD)에 붙여 호스트 키 검증, 전송, 경로 이탈 차단을 확인합니다.
 */
class SftpIntegrationTest {

    private static final String USER = "app";
    private static final String PASSWORD = "secret";

    @TempDir
    static Path temp;

    private static SshServer server;
    private static Path root;
    private static Path knownHosts;
    private static Path emptyKnownHosts;
    private static Path wrongKnownHosts;

    /** SSH connections open on the server now, and the most seen since the last reset | 서버에 열린 SSH 연결 수, 마지막 초기화 이후 최댓값 */
    private static final AtomicInteger openConnections = new AtomicInteger();
    private static final AtomicInteger peakConnections = new AtomicInteger();
    private static final AtomicInteger authentications = new AtomicInteger();
    private static final AtomicInteger peakAuthentications = new AtomicInteger();
    private static volatile long authDelayMillis = 0;
    /** Delay before each of the server's first answer, the end of the key exchange and the login | 서버의 첫 응답·키 교환 끝·로그인마다 늦추는 시간 */
    private static volatile long handshakeDelayMillis = 0;
    /** The only public key the server accepts (set by the ssh-agent tests) | 서버가 받아 주는 공개 키 (ssh-agent 시험이 정함) */
    private static volatile PublicKey acceptedPublicKey;
    /** While set, the server never answers a delete but keeps the connection alive | 설정된 동안 서버가 연결은 둔 채 삭제에 답하지 않음 */
    private static volatile java.util.concurrent.CountDownLatch deleteBlocked;

    @BeforeAll
    static void startServer() throws IOException, java.security.GeneralSecurityException {
        root = Files.createDirectories(temp.resolve("sftp-root"));
        var hostKeys = new SimpleGeneratorHostKeyProvider(temp.resolve("hostkey.ser"));

        server = SshServer.setUpDefaultServer();
        server.setHost("127.0.0.1");
        server.setPort(0);
        server.setKeyPairProvider(hostKeys);
        server.setPasswordAuthenticator((user, password, session) -> {
            // Counts handshakes in progress; authDelayMillis makes them overlap | 진행 중인 인증 수를 셈 (지연을 주면 겹침)
            peakAuthentications.accumulateAndGet(authentications.incrementAndGet(), Math::max);
            try {
                Thread.sleep(authDelayMillis + handshakeDelayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                authentications.decrementAndGet();
            }
            return USER.equals(user) && PASSWORD.equals(password);
        });
        server.setPublickeyAuthenticator((user, key, session) -> USER.equals(user) && acceptedPublicKey != null
                && org.apache.sshd.common.config.keys.KeyUtils.compareKeys(acceptedPublicKey, key));
        var sftpSubsystem = new SftpSubsystemFactory();
        sftpSubsystem.addSftpEventListener(new org.apache.sshd.sftp.server.SftpEventListener() {
            @Override
            public void removing(org.apache.sshd.server.session.ServerSession session, Path path, boolean isDirectory) {
                var blocked = deleteBlocked;
                if (blocked != null) {
                    try {
                        blocked.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        });
        server.setSubsystemFactories(List.of(sftpSubsystem));
        server.setFileSystemFactory(new VirtualFileSystemFactory(root));
        server.addSessionListener(new SessionListener() {
            @Override
            public void sessionCreated(Session session) {
                peakConnections.accumulateAndGet(openConnections.incrementAndGet(), Math::max);
                delayHandshake();
            }

            @Override
            public void sessionEvent(Session session, Event event) {
                if (event == Event.KeyEstablished) {
                    delayHandshake();
                }
            }

            @Override
            public void sessionClosed(Session session) {
                openConnections.decrementAndGet();
            }
        });
        server.start();

        PublicKey hostKey = hostKeys.loadKeys(null).iterator().next().getPublic();
        knownHosts = Files.writeString(temp.resolve("known_hosts"), knownHostsLine(hostKey) + "\n");
        emptyKnownHosts = Files.writeString(temp.resolve("known_hosts_empty"), "");
        // Same host, different key: what a man-in-the-middle presents | 같은 호스트, 다른 키 (중간자가 제시하는 키)
        KeyPair other = KeyPairGenerator.getInstance(hostKey.getAlgorithm()).generateKeyPair();
        wrongKnownHosts = Files.writeString(temp.resolve("known_hosts_wrong"), knownHostsLine(other.getPublic()) + "\n");
    }

    /**
     * Waits until the previous test's connections are closed on the server, so a test's baseline count is not off by a
     * connection still closing | 앞 시험의 연결이 서버에서 다 닫힐 때까지 기다려, 닫히는 중인 연결 때문에 시험의 기준 연결 수가 어긋나지 않게 함
     */
    @BeforeEach
    void awaitPreviousConnectionsClosed() throws InterruptedException {
        awaitConnectionsAtMost(0);
    }

    @AfterAll
    static void stopServer() throws IOException {
        server.stop(true);
    }

    private static String knownHostsLine(PublicKey key) throws IOException {
        // 옛 sshd(2.9 — Spring Integration 6.0)는 IP 를 이름으로 바꿔 비교하므로 이름도 함께 적는다(spring60Test)
        var name = java.net.InetAddress.getByName("127.0.0.1").getHostName();
        return "[127.0.0.1]:" + server.getPort() + ",[" + name + "]:" + server.getPort() + " " + PublicKeyEntry.toString(key);
    }

    private static ByteArrayInputStream data(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * A server that keeps the connection but stops answering fails the request in time, and the next one gets another
     * connection | 연결은 둔 채 답하지 않는 서버: 제때 실패하고 다음 요청은 다른 연결을 씀
     */
    private static void assertFailsWhenTheServerStopsAnswering(FileManager files, String savePath) throws IOException {
        files.writeFile(data("x"), savePath, "a.txt");
        deleteBlocked = new java.util.concurrent.CountDownLatch(1);
        try {
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10),
                    () -> assertThrows(S2RuntimeException.class, () -> files.deleteFile(savePath, "a.txt")));
            // The pool holds one connection, so this works only if the stuck one was dropped | 풀이 1개라 멈춘 연결을 버려야만 됨
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10),
                    () -> files.writeFile(data("y"), savePath, "b.txt"));
        } finally {
            deleteBlocked.countDown();
            deleteBlocked = null;
        }
        assertEquals("y", Files.readString(root.resolve(savePath.substring(1)).resolve("b.txt")));
    }

    /** Walks the causes: the manager wraps the JSch/MINA error | 원인을 따라감 (관리자가 JSch/MINA 오류를 감쌈) */
    private static String causes(Throwable e) {
        var sb = new StringBuilder();
        for (var t = e; t != null; t = t.getCause()) {
            sb.append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append(" | ");
        }
        return sb.toString();
    }

    /**
     * The overwrite rule every FileManager follows: refuse by default, replace only when asked | 모든 FileManager 규칙: 기본 거부, 요청 시에만 덮어씀
     */
    static void assertOverwriteContract(FileManager files, String savePath, java.util.function.Supplier<String> stored)
            throws IOException {
        assertEquals(3, files.writeFile(data("one"), savePath, "same.txt"));
        var e = assertThrows(S2RuntimeException.class, () -> files.writeFile(data("two"), savePath, "same.txt"));
        assertTrue(causes(e).contains("already exists"), causes(e));
        // Every manager reports it in the user's language, through its wrapping exceptions | 모든 관리자가 사용자 언어로 (감싼 예외 너머)
        assertEquals("same.txt은(는) 이미 있는 파일입니다.",
                io.github.devers2.s2util.message.S2Localizable.findLocalizedMessage(e, java.util.Locale.KOREAN).orElseThrow());
        assertEquals("one", stored.get(), "a refused write must not change the file");
        assertTrue(e instanceof S2FileExistsException, "callers can tell it apart: " + e.getClass());

        // 경로가 잘못돼 저장하지 못해도 받은 스트림은 약속대로 닫는다
        var closed = new java.util.concurrent.atomic.AtomicBoolean();
        assertThrows(S2RuntimeException.class, () -> files.writeFile(new java.io.FilterInputStream(data("x")) {
            @Override
            public void close() {
                closed.set(true);
            }
        }, savePath, "../escape.txt"));
        assertTrue(closed.get(), "the stream must be closed when the path is refused");

        assertEquals(5, files.writeFile(data("three"), savePath, "same.txt", true));
        assertEquals("three", stored.get());
        files.deleteFile(savePath, "same.txt");
    }

    /** Gives some bytes, then fails like a dropped upload | 일부를 준 뒤 끊긴 업로드처럼 실패 */
    private static java.io.InputStream failingAfter(String text) {
        return new java.io.SequenceInputStream(data(text), new java.io.InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("source broke");
            }
        });
    }

    /**
     * A name with sub folders creates them, and a failed new upload leaves no partial file behind | 하위 폴더가 있는 이름은 폴더를 만들고, 실패한 새 업로드는 파일을 남기지 않음
     */
    static void assertSubFoldersAndCleanup(FileManager files, String savePath, Path localDir) throws IOException {
        assertEquals(2, files.writeFile(data("hi"), savePath, "sub/deep/n.txt"));
        assertEquals("hi", Files.readString(localDir.resolve("sub/deep/n.txt")));
        files.deleteFile(savePath, "sub/deep/n.txt");

        assertThrows(S2RuntimeException.class, () -> files.writeFile(failingAfter("partial"), savePath, "broken.txt"));
        assertFalse(Files.exists(localDir.resolve("broken.txt")), "a failed new upload must not leave a partial file");
        // Large enough that answers to sent data are still pending when it breaks | 끊길 때 보낸 데이터의 응답이 아직 밀려 있을 만큼 큰 경우
        assertThrows(S2RuntimeException.class, () -> files.writeFile(failingAfter("x".repeat(1_000_000)), savePath, "broken.txt"));
        assertFalse(Files.exists(localDir.resolve("broken.txt")), "a large failed upload must not leave a partial file");
        assertEquals(2, files.writeFile(data("ok"), savePath, "broken.txt"), "the name must be free again");
        files.deleteFile(savePath, "broken.txt");
    }

    private static void delayHandshake() {
        try {
            Thread.sleep(handshakeDelayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Starts counting the peak from the connections open now | 지금 열린 연결 수부터 최댓값을 다시 셈 */
    private static int resetPeak() {
        var now = openConnections.get();
        peakConnections.set(now);
        return now;
    }

    /** Waits until the server has at most the given number of connections | 서버 연결 수가 주어진 수 이하가 될 때까지 기다림 */
    private static void awaitConnectionsAtMost(int count) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (openConnections.get() > count && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertTrue(openConnections.get() <= count, "connections left open: " + openConnections.get());
    }

    /**
     * Resumable writes continue a partial file, start over when it cannot be continued, keep the overwrite rule, and
     * can be discarded | 이어 쓰기는 부분 파일 뒤에 이어 쓰고, 이어 쓸 수 없으면 처음부터 쓰며, 덮어쓰기 규칙을 지키고, 지울 수 있음
     */
    static void assertResume(FileManager files, String savePath, Path remoteDir) throws IOException {
        Files.createDirectories(remoteDir);
        var source = Files.writeString(temp.resolve("resume-source-" + savePath.substring(1)), "ABCDEFGHIJ");

        // A different prefix proves the first 5 bytes were not sent again | 앞부분을 다르게 두어 다시 보내지 않았음을 증명
        Files.writeString(remoteDir.resolve(".r.txt.key1.s2part"), "abcde");
        assertEquals(10, files.writeFile(source, savePath, "r.txt", false, "key1"));
        assertEquals("abcdeFGHIJ", read(remoteDir.resolve("r.txt")));
        assertFalse(Files.exists(remoteDir.resolve(".r.txt.key1.s2part")), "the partial file becomes the target");

        // A partial file larger than the source cannot be continued | 원본보다 큰 부분 파일은 이어 쓸 수 없음
        Files.writeString(remoteDir.resolve(".r2.txt.key2.s2part"), "0123456789012345");
        assertEquals(10, files.writeFile(source, savePath, "r2.txt", false, "key2"));
        assertEquals("ABCDEFGHIJ", read(remoteDir.resolve("r2.txt")));

        var e = assertThrows(S2RuntimeException.class, () -> files.writeFile(source, savePath, "r.txt", false, "key3"));
        assertTrue(causes(e).contains("already exists"), causes(e));
        assertEquals("abcdeFGHIJ", read(remoteDir.resolve("r.txt")), "not overwritten");
        assertEquals(10, files.writeFile(source, savePath, "r.txt", true, "key4"));
        assertEquals("ABCDEFGHIJ", read(remoteDir.resolve("r.txt")), "overwritten when asked");

        Files.writeString(remoteDir.resolve(".d.txt.key5.s2part"), "abc");
        files.discardPartial(savePath, "d.txt", "key5");
        assertFalse(Files.exists(remoteDir.resolve(".d.txt.key5.s2part")));

        assertThrows(IllegalArgumentException.class, () -> files.writeFile(source, savePath, "x.txt", false, "../bad"));
        assertEquals(10, files.writeFile(source, savePath, "plain.txt", false, null), "null key writes normally");
        try (var listing = Files.list(remoteDir)) {
            assertTrue(listing.noneMatch(f -> f.getFileName().toString().endsWith(".s2part")), "no partial files left");
        }
    }

    /** Waits until the server has at least the given number of connections | 서버 연결 수가 주어진 수 이상이 될 때까지 기다림 */
    private static void awaitConnectionsAtLeast(int count) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (openConnections.get() < count && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertTrue(openConnections.get() >= count, "connections open: " + openConnections.get() + ", expected " + count);
    }

    /**
     * Many parallel uploads through a small pool all succeed and never open more connections than the pool allows | 작은 풀로
     * 많은 업로드를 동시에 해도 모두 성공하고 풀 상한보다 많은 연결을 열지 않음
     */
    static void assertBulkUploads(FileManager files, String savePath, int maxConnections) throws Exception {
        var baseline = resetPeak();
        var executor = Executors.newFixedThreadPool(16);
        try {
            var futures = new java.util.ArrayList<Future<Long>>();
            for (var i = 0; i < 60; i++) {
                var n = i;
                Callable<Long> upload = () -> files.writeFile(data("file-" + n), savePath, "b" + n + ".txt");
                futures.add(executor.submit(upload));
            }
            for (var future : futures) {
                future.get(120, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
        for (var i = 0; i < 60; i++) {
            assertEquals("file-" + i, read(root.resolve(savePath.substring(1)).resolve("b" + i + ".txt")));
        }
        assertTrue(peakConnections.get() - baseline <= maxConnections,
                "opened " + (peakConnections.get() - baseline) + " connections for a pool of " + maxConnections);
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /**
     * Logging in with ssh-agent when there is no usable private key file and no password | 쓸 수 있는 개인키 파일·비밀번호가 없을 때
     * ssh-agent 로 인증
     * <p>
     * 실제 {@code ssh-agent} 를 임시 소켓으로 띄운다(없으면 건너뜀). 환경 변수 SSH_AUTH_SOCK 은 시험에서 바꿀 수 없어
     * {@link JschSessionFactory#sshAuthSock} 으로 그 소켓을 가리킨다.
     */
    @Nested
    class SshAgent {

        private Process agent;
        private Path socket;

        @BeforeEach
        void startAgent() throws Exception {
            org.junit.jupiter.api.Assumptions.assumeTrue(commandExists("ssh-agent") && commandExists("ssh-add")
                    && commandExists("ssh-keygen"), "ssh-agent, ssh-add and ssh-keygen are needed");
            socket = Files.createTempDirectory(temp, "agent").resolve("sock");
            agent = new ProcessBuilder("ssh-agent", "-D", "-a", socket.toString()).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            for (int i = 0; i < 100 && !Files.exists(socket); i++) {
                Thread.sleep(50);
            }
            assertTrue(Files.exists(socket), "ssh-agent did not start");
            JschSessionFactory.sshAuthSock = socket.toString();
        }

        @org.junit.jupiter.api.AfterEach
        void stopAgent() {
            JschSessionFactory.sshAuthSock = null;
            acceptedPublicKey = null;
            if (agent != null) {
                agent.destroy();
            }
        }

        private S2SftpFileManagerImpl manager(String privateKeyPath) {
            return new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, privateKeyPath, null, null, 2, 0, 3000,
                    knownHosts.toString(), false);
        }

        /** Makes a key, lets the server accept it and adds it to the agent | 키를 만들어 서버가 받게 하고 에이전트에 넣음 */
        private void addKeyToAgent() throws Exception {
            var key = Files.createTempDirectory(temp, "key").resolve("id_ecdsa");
            run("ssh-keygen", "-q", "-t", "ecdsa", "-b", "256", "-N", "", "-f", key.toString());
            acceptedPublicKey = PublicKeyEntry.parsePublicKeyEntry(Files.readString(Path.of(key + ".pub")).trim())
                    .resolvePublicKey(null, Map.of(), null);
            run("ssh-add", "-q", key.toString());
        }

        private void run(String... command) throws Exception {
            var pb = new ProcessBuilder(command).redirectErrorStream(true);
            pb.environment().put("SSH_AUTH_SOCK", socket.toString());
            var p = pb.start();
            var out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(0, p.waitFor(), String.join(" ", command) + ": " + out);
        }

        @Test
        void usesTheAgentKeyWhenNoKeyPathIsGiven() throws Exception {
            addKeyToAgent();
            try (var sftp = manager(null)) {
                assertEquals(5, sftp.writeFile(data("agent"), "/agent", "a.txt"));
                assertEquals("agent", Files.readString(root.resolve("agent/a.txt")));
            }
        }

        @Test
        void usesTheAgentKeyWhenTheKeyFileIsMissingOrNotAKey() throws Exception {
            addKeyToAgent();
            var notAKey = Files.writeString(temp.resolve("not-a-key"), "not a key");
            for (var path : List.of(temp.resolve("missing-key").toString(), notAKey.toString())) {
                try (var sftp = manager(path)) {
                    assertEquals(1, sftp.writeFile(data("x"), "/agent-fallback", Path.of(path).getFileName() + ".txt"));
                }
            }
        }

        @Test
        void anEmptyAgentFailsAtOnceWithTheReason() {
            try (var sftp = manager(temp.resolve("missing-key").toString())) {
                long start = System.nanoTime();
                var e = assertThrows(RuntimeException.class, () -> sftp.writeFile(data("x"), "/agent-empty", "a.txt"));
                long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                // 다시 해도 같으므로 재시도(0.5~1.5초 쉬며 3번)하지 않는다
                assertTrue(millis < 1000, "took " + millis + " ms");
                assertTrue(causes(e).contains("has no keys") && causes(e).contains("missing-key"), causes(e));
            }
        }

        @Test
        void noAgentSocketSaysSo() {
            JschSessionFactory.sshAuthSock = "";
            try (var sftp = manager(null)) {
                var e = assertThrows(RuntimeException.class, () -> sftp.writeFile(data("x"), "/agent-none", "a.txt"));
                assertTrue(causes(e).contains("SSH_AUTH_SOCK is not set"), causes(e));
            }
        }

        private boolean commandExists(String name) {
            try {
                return new ProcessBuilder("sh", "-c", "command -v " + name).start().waitFor() == 0;
            } catch (Exception e) {
                return false;
            }
        }
    }

    @Nested
    class Jsch {

        private S2SftpFileManagerImpl manager(String knownHostsPath, boolean allowUnknownHosts) {
            return new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 2, 0, 3000,
                    knownHostsPath, allowUnknownHosts);
        }

        @Test
        void transfersWhenTheHostKeyIsKnown() throws IOException {
            try (var sftp = manager(knownHosts.toString(), false)) {
                assertEquals(5, sftp.writeFile(data("hello"), "/upload/2026", "a.txt"));
                assertEquals("hello", Files.readString(root.resolve("upload/2026/a.txt")));

                try (var in = sftp.readFile("/upload/2026", "a.txt")) {
                    assertEquals("hello", new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
                var duplicate = assertThrows(S2RuntimeException.class,
                        () -> sftp.writeFile(data("x"), "/upload/2026", "a.txt"));
                assertTrue(causes(duplicate).contains("already exists"), causes(duplicate));

                sftp.deleteFile("/upload/2026", "a.txt");
                assertFalse(Files.exists(root.resolve("upload/2026/a.txt")));
            }
        }

        @Test
        void failsWhenTheServerStopsAnswering() throws IOException {
            System.setProperty("s2.sftp.responseTimeoutMs", "1000");
            try (var sftp = new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 1, 0,
                    3000, knownHosts.toString(), false)) {
                assertFailsWhenTheServerStopsAnswering(sftp, "/stuck-jsch");
            } finally {
                System.clearProperty("s2.sftp.responseTimeoutMs");
            }
        }

        // JSch 는 경로의 '*'·'?' 를 와일드카드로 읽어, 하나만 맞으면 다른 파일을 읽거나 지웠다
        @Test
        void wildcardCharactersInNamesAreLiteral() throws IOException {
            var source = Files.writeString(Files.createTempFile("s2kit-", ".txt"), "resumable");
            try (var sftp = manager(knownHosts.toString(), false)) {
                sftp.writeFile(data("other"), "/glob", "계약서1.txt");
                assertThrows(S2RuntimeException.class, () -> sftp.readFile("/glob", "계약서?.txt"));
                sftp.deleteFile("/glob", "*.txt");
                assertTrue(Files.exists(root.resolve("glob/계약서1.txt")), "a pattern must not delete another file");

                for (var name : List.of("계약서?.txt", "*.txt", "[a]?*.txt", "d?r*/x.txt")) {
                    assertEquals(4, sftp.writeFile(data("mine"), "/glob", name), name);
                    assertEquals("mine", Files.readString(root.resolve("glob").resolve(name)), name);
                    assertThrows(S2FileExistsException.class, () -> sftp.writeFile(data("again"), "/glob", name), name);
                    try (var in = sftp.readFile("/glob", name)) {
                        assertEquals("mine", new String(in.readAllBytes(), StandardCharsets.UTF_8), name);
                    }
                    assertEquals(9, sftp.writeFile(source, "/glob", name, true, "key1"), name);
                    assertEquals("resumable", Files.readString(root.resolve("glob").resolve(name)), name);
                    sftp.deleteFile("/glob", name);
                    assertFalse(Files.exists(root.resolve("glob").resolve(name)), name);
                }
                assertEquals("other", Files.readString(root.resolve("glob/계약서1.txt")));
            } finally {
                Files.delete(source);
            }
        }

        private JschSessionFactory factory(int maxTotal, int maxWaitMillis) {
            return new JschSessionFactory("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, maxTotal, 0, maxWaitMillis,
                    knownHosts.toString(), false);
        }

        // 풀을 다시 만든 뒤 반납한 세션은 새 풀이 모르는 객체라 조용히 무시되어 연결이 끝까지 남았다
        @Test
        void sessionsFromAReplacedPoolAreClosedWhenReturned() throws Exception {
            var baseline = openConnections.get();
            var factory = factory(4, 3000);
            var returned = factory.getSession();
            var discarded = factory.getSession();
            factory.forceResetPool();
            assertTrue(returned.isConnected(), "a session in use survives the reset");
            factory.returnSession(returned);
            factory.discardSession(discarded);
            assertFalse(returned.isConnected());
            assertFalse(discarded.isConnected());

            var current = factory.getSession();
            factory.returnSession(current);
            assertTrue(current.isConnected(), "the current pool keeps its session");
            factory.returnSession(current); // 두 번 반납해도 다른 곳이 빌릴 수 있는 세션이 되지 않는다
            factory.close();
            awaitConnectionsAtMost(baseline);
        }

        // 기다리다 시간이 다 된 직후 세션이 반납되면 사용 중인 수가 상한보다 적어 보여, 멀쩡한 풀을 다시 만들었다
        @Test
        void anOverloadedPoolIsNotReplaced() throws Exception {
            var baseline = openConnections.get();
            var factory = factory(1, 300);
            // 미리 연결해 둔다: 느린 CI 에서 연결이 0.3초 제한에 걸려 다시 시도하면, 서버가 앞의 것을 닫기 전이라 2개로 세어진다
            factory.returnSession(factory.getSession());
            awaitConnectionsAtMost(baseline + 1);
            resetPeak();
            var executor = Executors.newFixedThreadPool(6);
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            try {
                var futures = new java.util.ArrayList<Future<?>>();
                for (var i = 0; i < 6; i++) {
                    futures.add(executor.submit(() -> {
                        while (System.nanoTime() < deadline) {
                            com.jcraft.jsch.Session session = null;
                            try {
                                session = factory.getSession();
                                Thread.sleep(310);
                            } catch (Exception busy) {
                                // 과부하이므로 얻지 못하는 것은 정상
                            } finally {
                                factory.returnSession(session);
                            }
                        }
                    }));
                }
                for (var future : futures) {
                    future.get(60, TimeUnit.SECONDS);
                }
            } finally {
                executor.shutdownNow();
                factory.close();
            }
            assertEquals(1, peakConnections.get() - baseline, "only one connection for a pool of one");
            awaitConnectionsAtMost(baseline);
        }

        // 서버가 느려 새 연결이 대기 시간보다 오래 걸리면, 맺는 중인 연결을 세지 않아 멀쩡한 풀을 고장으로 보고 다시 만들었다
        @Test
        void aSlowNewConnectionDoesNotReplaceThePool() throws Exception {
            var baseline = resetPeak();
            var factory = factory(1, 1000);
            var executor = Executors.newFixedThreadPool(2);
            handshakeDelayMillis = 400; // 응답은 저마다 1초 제한 안에 오지만, 합치면 대기 시간 1초를 넘는다
            try {
                var futures = new java.util.ArrayList<Future<?>>();
                for (var i = 0; i < 2; i++) {
                    futures.add(executor.submit(() -> {
                        com.jcraft.jsch.Session session = null;
                        try {
                            session = factory.getSession();
                            Thread.sleep(1800); // 기다리던 쪽이 다시 시도할 때까지 쥐고 있는다
                        } catch (Exception busy) {
                            // 과부하이므로 얻지 못하는 것은 정상
                        } finally {
                            factory.returnSession(session);
                        }
                    }));
                }
                for (var future : futures) {
                    future.get(60, TimeUnit.SECONDS);
                }
            } finally {
                handshakeDelayMillis = 0;
                executor.shutdownNow();
                factory.close();
            }
            assertEquals(1, peakConnections.get() - baseline, "only one connection for a pool of one");
            awaitConnectionsAtMost(baseline);
        }

        // 만든 폴더를 기억하는 동안 서버에서 그 폴더가 지워지면, 기억이 만료될 때까지(기본 5분) 업로드가 계속 실패했다
        @Test
        void recreatesAFolderRemovedOnTheServer() throws IOException {
            var source = Files.writeString(Files.createTempFile("s2kit-", ".txt"), "resumable");
            try (var sftp = manager(knownHosts.toString(), false)) {
                sftp.writeFile(data("first"), "/gone/sub", "a.txt");
                Files.delete(root.resolve("gone/sub/a.txt"));
                Files.delete(root.resolve("gone/sub"));
                Files.delete(root.resolve("gone"));
                assertEquals(6, sftp.writeFile(data("second"), "/gone/sub", "a.txt"));
                assertEquals("second", Files.readString(root.resolve("gone/sub/a.txt")));

                Files.delete(root.resolve("gone/sub/a.txt"));
                Files.delete(root.resolve("gone/sub"));
                assertEquals(9, sftp.writeFile(source, "/gone/sub", "b.txt", false, "key1"));
                assertEquals("resumable", Files.readString(root.resolve("gone/sub/b.txt")));
            } finally {
                Files.delete(source);
            }
        }

        @Test
        void readingAMissingFileSaysNotFound() {
            try (var sftp = manager(knownHosts.toString(), false)) {
                // 호출 측이 다른 파일로 대체할 수 있게 "내려받기 실패"가 아니라 "없음"으로 알린다 (S3 구현과 같음)
                var e = assertThrows(S2FileNotFoundException.class, () -> sftp.readFile("/missing", "none.txt"));
                assertTrue(e.getMessage().startsWith("Remote file not found"), e.getMessage());
                assertEquals("none.txt을(를) 찾을 수 없습니다.",
                        io.github.devers2.s2util.message.S2Localizable.findLocalizedMessage(e, java.util.Locale.KOREAN).orElseThrow());
                // 세션은 풀로 돌아가 다음 요청이 그대로 된다
                assertEquals(1, sftp.writeFile(data("x"), "/missing", "now.txt"));
            }
        }

        @Test
        void overwritesOnlyWhenAsked() throws IOException {
            try (var sftp = manager(knownHosts.toString(), false)) {
                assertOverwriteContract(sftp, "/ow-jsch", () -> read(root.resolve("ow-jsch/same.txt")));
                assertSubFoldersAndCleanup(sftp, "/sub-jsch", root.resolve("sub-jsch"));
            }
        }

        @Test
        void bulkUploadsStayWithinThePool() throws Exception {
            try (var sftp = manager(knownHosts.toString(), false)) {
                assertBulkUploads(sftp, "/bulk-jsch", 2);
            }
        }

        @Test
        void anUploadQueueKeepsServerConnectionsAtItsParallelism() throws Exception {
            var baseline = resetPeak();
            // A large pool, but the queue sends only 3 at a time | 풀은 크지만 큐가 한 번에 3건만 보냄
            try (var sftp = new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 32, 0,
                    3000, knownHosts.toString(), false);
                    var queue = S2UploadQueue.builder(sftp).concurrency(3).tempDir(temp.resolve("queue-tmp"))
                            .minFreeDiskBytes(0).build()) {
                var futures = new java.util.ArrayList<java.util.concurrent.CompletableFuture<Long>>();
                for (var i = 0; i < 100; i++) {
                    futures.add(queue.submit(data("q-" + i), "/queued", "q" + i + ".txt"));
                }
                java.util.concurrent.CompletableFuture.allOf(futures.toArray(new java.util.concurrent.CompletableFuture[0]))
                        .get(120, TimeUnit.SECONDS);
            }
            for (var i = 0; i < 100; i++) {
                assertEquals("q-" + i, read(root.resolve("queued/q" + i + ".txt")));
            }
            assertTrue(peakConnections.get() - baseline <= 3, "connections: " + (peakConnections.get() - baseline));
        }

        @Test
        void aFullPoolMakesCallersWaitInsteadOfOpeningMore() throws Exception {
            var baseline = resetPeak();
            try (var sftp = new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 2, 0, 500,
                    knownHosts.toString(), false)) {
                sftp.writeFile(data("x"), "/full", "x.txt", true);
                // Two open downloads hold both sessions | 열린 다운로드 두 개가 세션 두 개를 모두 붙잡음
                try (var first = sftp.readFile("/full", "x.txt"); var second = sftp.readFile("/full", "x.txt")) {
                    var e = assertThrows(S2RuntimeException.class, () -> sftp.readFile("/full", "x.txt"));
                    assertTrue(causes(e).contains("Retries exhausted"), causes(e));
                    assertTrue(peakConnections.get() - baseline <= 2,
                            "a busy pool must not be rebuilt with more connections: " + (peakConnections.get() - baseline));
                }
                // Sessions are free again once the streams are closed | 스트림을 닫으면 세션을 다시 쓸 수 있음
                try (var in = sftp.readFile("/full", "x.txt")) {
                    assertEquals("x", new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
                sftp.deleteFile("/full", "x.txt");
            }
        }

        @Test
        void minIdleSessionsAreOpenedBeforeTheFirstRequest() throws Exception {
            var baseline = openConnections.get();
            try (var sftp = new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 4, 3, 3000,
                    knownHosts.toString(), false)) {
                awaitConnectionsAtLeast(baseline + 3);
            }
            awaitConnectionsAtMost(baseline);
        }

        @Test
        void resumesAPartialUpload() throws IOException {
            try (var sftp = manager(knownHosts.toString(), false)) {
                assertResume(sftp, "/resume-jsch", root.resolve("resume-jsch"));
            }
        }

        @Test
        void theConstructorLimitsParallelNewConnections() throws Exception {
            authDelayMillis = 200;
            try {
                for (var limit : new int[] { 1, 3 }) {
                    peakAuthentications.set(0);
                    try (var sftp = new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 6,
                            0, 10_000, knownHosts.toString(), false, limit)) {
                        assertBulkUploads(sftp, "/connects-" + limit, 6);
                    }
                    assertTrue(peakAuthentications.get() <= limit,
                            "limit " + limit + " but " + peakAuthentications.get() + " handshakes overlapped");
                    if (limit > 1) {
                        assertTrue(peakAuthentications.get() > 1, "a limit above 1 lets handshakes overlap");
                    }
                }
            } finally {
                authDelayMillis = 0;
            }
            assertThrows(IllegalArgumentException.class, () -> new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER,
                    null, null, PASSWORD, 2, 0, 1000, knownHosts.toString(), false, 0));
        }

        @Test
        void aClosedManagerFailsAtOnce() {
            var sftp = manager(knownHosts.toString(), false);
            sftp.close();
            var started = System.nanoTime();
            var e = assertThrows(S2RuntimeException.class, () -> sftp.writeFile(data("x"), "/closed", "x.txt"));
            assertTrue(causes(e).contains("closed"), causes(e));
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 1000, "no retries after close");
        }

        @Test
        void refusesAServerMissingFromKnownHosts() {
            try (var sftp = manager(emptyKnownHosts.toString(), false)) {
                var e = assertThrows(S2RuntimeException.class, () -> sftp.writeFile(data("x"), "/upload", "b.txt"));
                assertTrue(causes(e).contains("reject HostKey"), causes(e));
            }
            assertFalse(Files.exists(root.resolve("upload/b.txt")));
        }

        @Test
        void refusesAChangedHostKey() {
            try (var sftp = manager(wrongKnownHosts.toString(), false)) {
                var e = assertThrows(S2RuntimeException.class, () -> sftp.writeFile(data("x"), "/upload", "c.txt"));
                assertTrue(causes(e).contains("reject HostKey"), causes(e));
            }
            assertFalse(Files.exists(root.resolve("upload/c.txt")));
        }

        @Test
        void defaultChecksTheUserKnownHostsFile() throws IOException {
            // An empty home without ~/.ssh/known_hosts: refused, never trusted by default | known_hosts 없는 홈: 기본은 거부
            var home = Files.createDirectories(temp.resolve("home"));
            var original = System.getProperty("user.home");
            System.setProperty("user.home", home.toString());
            try {
                try (var sftp = new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 2, 0,
                        3000)) {
                    assertThrows(S2RuntimeException.class, () -> sftp.writeFile(data("x"), "/upload", "d.txt"));
                }
                // ~/.ssh/known_hosts with the server key: accepted | 서버 키가 있으면 허용
                Files.createDirectories(home.resolve(".ssh"));
                Files.copy(knownHosts, home.resolve(".ssh/known_hosts"));
                try (var sftp = new S2SftpFileManagerImpl("127.0.0.1", server.getPort(), USER, null, null, PASSWORD, 2, 0,
                        3000)) {
                    assertEquals(1, sftp.writeFile(data("x"), "/upload", "d.txt"));
                    sftp.deleteFile("/upload", "d.txt");
                }
            } finally {
                System.setProperty("user.home", original);
            }
        }

        @Test
        void allowUnknownHostsSkipsVerificationOnlyWhenAsked() throws IOException {
            try (var sftp = manager(null, true)) {
                assertEquals(1, sftp.writeFile(data("y"), "/upload", "e.txt"));
                sftp.deleteFile("/upload", "e.txt");
            }
        }

        @Test
        void pathsCannotLeaveTheSavePath() {
            try (var sftp = manager(knownHosts.toString(), false)) {
                assertThrows(S2RuntimeException.class, () -> sftp.writeFile(data("x"), "/upload", "../escaped.txt"));
                assertThrows(S2RuntimeException.class, () -> sftp.readFile("/upload", "../../etc/passwd"));
                assertThrows(S2RuntimeException.class, () -> sftp.deleteFile("/upload", "/etc/passwd"));
            }
            assertFalse(Files.exists(root.resolve("escaped.txt")));
        }
    }

    @Nested
    class Spring {

        private AnnotationConfigApplicationContext context(Map<String, Object> extra) {
            Map<String, Object> properties = new HashMap<>();
            properties.put("sftp.host", "127.0.0.1");
            properties.put("sftp.port", server.getPort());
            properties.put("sftp.user", USER);
            properties.put("sftp.password", PASSWORD);
            properties.put("sftp.pool.min-idle", 0);
            properties.put("sftp.pool.max-total", 2);
            properties.putAll(extra);
            var context = new AnnotationConfigApplicationContext();
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", properties));
            context.register(SpringSftpConfig.class, SpringSftpFileManagerImpl.class);
            context.refresh();
            return context;
        }

        @Test
        void failsWhenTheServerStopsAnswering() throws IOException {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString(),
                    "sftp.pool.max-total", 1, "sftp.response-timeout-millis", 1000))) {
                assertFailsWhenTheServerStopsAnswering(context.getBean(SpringSftpFileManagerImpl.class),
                        "/stuck-spring");
            }
        }

        @Test
        void aSlowSourceIsNotCutByTheResponseTimeout() throws IOException {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString(),
                    "sftp.response-timeout-millis", 1000))) {
                var slow = new java.io.FilterInputStream(data("slow")) {
                    @Override
                    public int read(byte[] b, int off, int len) throws IOException {
                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return super.read(b, off, len);
                    }
                };
                assertEquals(4, context.getBean(SpringSftpFileManagerImpl.class).writeFile(slow, "/slow-source", "a.txt"));
            }
        }

        @Test
        void transfersWithPasswordAndKnownHosts() throws IOException {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                assertEquals(3, sftp.writeFile(data("abc"), "/spring", "f.txt"));
                assertEquals("abc", Files.readString(root.resolve("spring/f.txt")));
                try (var in = sftp.readFile("/spring", "f.txt")) {
                    assertEquals("abc", new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
                sftp.deleteFile("/spring", "f.txt");
                assertFalse(Files.exists(root.resolve("spring/f.txt")));
            }
        }

        @Test
        void overwritesOnlyWhenAsked() throws IOException {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                assertOverwriteContract(context.getBean(SpringSftpFileManagerImpl.class), "/ow-spring",
                        () -> read(root.resolve("ow-spring/same.txt")));
                assertSubFoldersAndCleanup(context.getBean(SpringSftpFileManagerImpl.class), "/sub-spring",
                        root.resolve("sub-spring"));
            }
        }

        @Test
        void bulkUploadsStayWithinThePool() throws Exception {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                assertBulkUploads(context.getBean(SpringSftpFileManagerImpl.class), "/bulk-spring", 2);
            }
        }

        @Test
        void anAbandonedDownloadStreamIsClosedAndItsSessionReturned() throws Exception {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString(),
                    "sftp.download-idle-timeout-millis", 300))) {
                var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                @SuppressWarnings("unchecked")
                var pool = (org.apache.commons.pool2.impl.GenericObjectPool<Object>) context.getBean(
                        org.apache.commons.pool2.impl.GenericObjectPool.class);
                sftp.writeFile(data("idle"), "/idle", "i.txt", true);
                var stream = sftp.readFile("/idle", "i.txt"); // never closed by the caller | 호출 측이 닫지 않음
                assertEquals(1, pool.getNumActive());
                var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (pool.getNumActive() > 0 && System.nanoTime() < deadline) {
                    Thread.sleep(50);
                }
                assertEquals(0, pool.getNumActive(), "the idle stream gave its session back");
                assertThrows(IOException.class, stream::read, "the stream is closed");
                stream.close(); // closing again is harmless | 다시 닫아도 문제없음
                assertEquals(0, pool.getNumActive());
                sftp.deleteFile("/idle", "i.txt");
            }
        }

        @Test
        void readingAMissingFileSaysNotFound() {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                var e = assertThrows(S2FileNotFoundException.class, () -> sftp.readFile("/missing-spring", "none.txt"));
                assertTrue(e.getMessage().startsWith("Remote file not found"), e.getMessage());
                assertEquals("none.txt을(를) 찾을 수 없습니다.",
                        io.github.devers2.s2util.message.S2Localizable.findLocalizedMessage(e, java.util.Locale.KOREAN).orElseThrow());
                // 세션은 풀로 돌아가 다음 요청이 그대로 된다
                assertEquals(1, sftp.writeFile(data("x"), "/missing-spring", "now.txt"));
            }
        }

        // 반납되지 않은 세션을 회수하는 시간(35분)을 빌린 때부터 재서, 그보다 오래 걸리는 정상 전송이 도중에 끊겼다
        @Test
        void aLongTransferKeepsItsSession() throws Exception {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                @SuppressWarnings("unchecked")
                var pool = (org.apache.commons.pool2.impl.GenericObjectPool<Object>) context.getBean(
                        org.apache.commons.pool2.impl.GenericObjectPool.class);
                // 앱이 쓰는 설정 그대로 회수 시간만 1초로 줄인다 (설정을 돌려주는 메서드가 없어 필드를 읽음)
                var field = org.apache.commons.pool2.impl.BaseGenericObjectPool.class.getDeclaredField("abandonedConfig");
                field.setAccessible(true);
                ((org.apache.commons.pool2.impl.AbandonedConfig) field.get(pool)).setRemoveAbandonedTimeout(java.time.Duration.ofSeconds(1));

                class SlowStream extends java.io.InputStream {
                    private int left = 10;

                    @Override
                    public int read() throws IOException {
                        if (left-- <= 0) {
                            return -1;
                        }
                        try {
                            Thread.sleep(200);
                            pool.evict(); // 풀 정비(1분 주기)를 앞당긴다
                        } catch (Exception e) {
                            throw new IOException(e);
                        }
                        return 'x';
                    }

                    @Override
                    public int read(byte[] b, int off, int len) throws IOException {
                        int value = read();
                        if (value < 0) {
                            return -1;
                        }
                        b[off] = (byte) value;
                        return 1;
                    }
                }
                assertEquals(10, sftp.writeFile(new SlowStream(), "/long", "l.txt", true));
                try (var in = sftp.readFile("/long", "l.txt")) {
                    for (int i = 0; i < 10; i++) {
                        assertEquals('x', in.read());
                        Thread.sleep(200);
                        pool.evict();
                    }
                }
                // 쓰지 않는 세션은 그대로 회수된다
                pool.borrowObject();
                Thread.sleep(1200);
                pool.evict();
                assertEquals(0, pool.getNumActive());
            }
        }

        @Test
        void aStreamInUseIsNotClosed() throws Exception {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString(),
                    "sftp.download-idle-timeout-millis", 400))) {
                var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                sftp.writeFile(data("abcdefghij"), "/busy", "b.txt", true);
                try (var stream = sftp.readFile("/busy", "b.txt")) {
                    var read = new StringBuilder();
                    for (var i = 0; i < 10; i++) {
                        read.append((char) stream.read()); // slow, but active | 느리지만 계속 읽음
                        Thread.sleep(100);
                    }
                    assertEquals("abcdefghij", read.toString());
                }
                sftp.deleteFile("/busy", "b.txt");
            }
        }

        @Test
        void resumesAPartialUpload() throws IOException {
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                assertResume(context.getBean(SpringSftpFileManagerImpl.class), "/resume-spring", root.resolve("resume-spring"));
            }
        }

        @Test
        void minIdleSessionsAreOpenedBeforeTheFirstRequest() throws Exception {
            var baseline = openConnections.get();
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString(), "sftp.pool.min-idle", 3,
                    "sftp.pool.max-total", 4))) {
                awaitConnectionsAtLeast(baseline + 3);
            }
            awaitConnectionsAtMost(baseline);
        }

        @Test
        void eachPooledSessionHasItsOwnConnectionAndClosingReleasesThem() throws Exception {
            var baseline = resetPeak();
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                sftp.writeFile(data("y"), "/own", "y.txt", true);
                try (var first = sftp.readFile("/own", "y.txt"); var second = sftp.readFile("/own", "y.txt")) {
                    // A shared session would put both on one connection | 공유 세션이면 둘이 연결 하나에 올라감
                    assertEquals(baseline + 2, openConnections.get());
                }
                sftp.deleteFile("/own", "y.txt");
            }
            awaitConnectionsAtMost(baseline);
        }

        /** Spring Integration 6.4 미만은 SshClient 를 멈추지 않아 풀이 대신 멈춘다 — 남으면 스레드가 앱을 내린 뒤에도 살아 있다 */
        @Test
        void closingTheContextStopsTheSshClient() throws Exception {
            org.apache.sshd.client.SshClient client;
            try (var context = context(Map.of("sftp.known-hosts-path", knownHosts.toString()))) {
                @SuppressWarnings("unchecked")
                var pool = (org.apache.commons.pool2.impl.GenericObjectPool<org.springframework.integration.sftp.session.SftpSession>) context
                        .getBean("sftpSessionPool");
                var session = pool.borrowObject();
                client = (org.apache.sshd.client.SshClient) session.getClientInstance().getSession().getFactoryManager();
                assertTrue(client.isStarted());
                pool.returnObject(session);
            }
            assertFalse(client.isStarted());
        }

        @Test
        void refusesUnknownOrChangedHostKeys() {
            for (var file : List.of(emptyKnownHosts, wrongKnownHosts)) {
                try (var context = context(Map.of("sftp.known-hosts-path", file.toString()))) {
                    var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                    assertThrows(RuntimeException.class, () -> sftp.writeFile(data("x"), "/spring", "g.txt"), file.toString());
                }
            }
            // No known_hosts and allow-unknown-hosts=false (the default): every connection is refused | 기본값은 모두 거부
            try (var context = context(Map.of())) {
                var sftp = context.getBean(SpringSftpFileManagerImpl.class);
                assertThrows(RuntimeException.class, () -> sftp.writeFile(data("x"), "/spring", "g.txt"));
            }
            assertFalse(Files.exists(root.resolve("spring/g.txt")));
        }

        @Test
        void needsAKeyOrAPassword() {
            var e = assertThrows(Exception.class,
                    () -> context(Map.of("sftp.password", "", "sftp.allow-unknown-hosts", true)).close());
            assertTrue(causes(e).contains("sftp.private-key-path or sftp.password"), causes(e));
        }
    }
}
