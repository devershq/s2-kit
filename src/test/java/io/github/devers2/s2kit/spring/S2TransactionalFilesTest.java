package io.github.devers2.s2kit.spring;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.devers2.s2kit.file.S2FileExistsException;
import io.github.devers2.s2kit.file.impl.S2FileManagerImpl;
import io.github.devers2.s2kit.spring.S2TransactionalFiles.StoredFile;
import io.github.devers2.s2util.exception.S2RuntimeException;

/** 트랜잭션을 따라가는 파일 저장(S2TransactionalFiles) — 커밋되면 남고 롤백되면 지워진다 */
class S2TransactionalFilesTest {

    @TempDir
    Path dir;

    private final TestTransactionManager transactions = new TestTransactionManager();
    private final TransactionTemplate tx = new TransactionTemplate(transactions);
    private final Store store = new Store();

    @Test
    void 커밋되면_남고_크기를_돌려준다() throws IOException {
        assertEquals(6L, tx.<Long> execute(status -> write("a.txt", "한글")).longValue());
        assertEquals("한글", Files.readString(dir.resolve("a.txt")));
        assertEquals(List.of(), store.deleted);
    }

    @Test
    void 예외로_롤백되면_그때까지_저장한_파일을_모두_지우고_예외는_그대로_전한다() {
        var failure = new IllegalStateException("DB 오류");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> {
            write("a.txt");
            write("b.txt");
            throw failure;
        })));
        assertEquals(Set.of(), names());
    }

    @Test
    void 예외_없이_롤백만_표시해도_지운다() {
        tx.executeWithoutResult(status -> {
            write("a.txt");
            status.setRollbackOnly();
        });
        assertEquals(Set.of(), names());
    }

    @Test
    void 두_번째_파일을_쓰다_실패하면_첫_파일도_지운다() {
        assertThrows(S2RuntimeException.class, () -> tx.executeWithoutResult(status -> {
            write("a.txt");
            S2TransactionalFiles.writeFile(store, new InputStream() {
                @Override
                public int read() throws IOException {
                    throw new IOException("connection lost");
                }
            }, dir.toString(), "b.txt");
        }));
        assertEquals(Set.of(), names());
        assertEquals(List.of("a.txt"), store.deleted, "쓰지 못한 파일은 지우려 하지 않는다");
    }

    @Test
    void 이미_있는_파일은_거절하고_롤백돼도_건드리지_않는다() throws IOException {
        Files.writeString(dir.resolve("same.txt"), "원본");
        assertThrows(S2FileExistsException.class, () -> tx.executeWithoutResult(status -> {
            write("new.txt");
            write("same.txt", "바꿀 내용");
        }));
        assertEquals("원본", Files.readString(dir.resolve("same.txt")));
        assertEquals(Set.of("same.txt"), names());
    }

    @Test
    void 덮어쓰기가_기본인_구현에서도_있는_파일을_바꾸지_않는다() throws IOException {
        Files.writeString(dir.resolve("same.txt"), "원본");
        var overwriting = new S2FileManagerImpl() {
            @Override
            public long writeFile(InputStream fileData, String savePath, String saveName) {
                return writeFile(fileData, savePath, saveName, true);
            }
        };
        assertThrows(S2FileExistsException.class, () -> tx.executeWithoutResult(
                status -> S2TransactionalFiles.writeFile(overwriting, data("바꿀 내용"), dir.toString(), "same.txt")));
        assertEquals("원본", Files.readString(dir.resolve("same.txt")));
    }

    @Test
    void 트랜잭션이_없으면_쓰지_않고_거절하며_스트림을_닫는다() {
        var closed = new AtomicBoolean();
        assertThrows(IllegalStateException.class,
                () -> S2TransactionalFiles.writeFile(store, closing(closed), dir.toString(), "a.txt"));
        assertTrue(closed.get());

        // 동기화만 켜진 빈 트랜잭션: SQL 은 하나씩 커밋되므로 예외가 나도 DB 기록은 남는다
        closed.set(false);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_SUPPORTS);
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(
                status -> S2TransactionalFiles.writeFile(store, closing(closed), dir.toString(), "a.txt")));
        assertTrue(closed.get());
        assertEquals(Set.of(), names());
    }

    @Test
    void 파일_관리자가_없어도_스트림을_닫는다() {
        var closed = new AtomicBoolean();
        assertThrows(NullPointerException.class, () -> tx.executeWithoutResult(
                status -> S2TransactionalFiles.writeFile(null, closing(closed), dir.toString(), "a.txt")));
        assertTrue(closed.get());
    }

    @Test
    void 안쪽에서_참여한_트랜잭션은_바깥_결과를_따른다() {
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(outer -> {
            tx.executeWithoutResult(inner -> write("inner.txt"));
            assertEquals(Set.of("inner.txt"), names(), "바깥이 끝나기 전에는 지우지 않는다");
            throw new IllegalStateException("바깥 실패");
        }));
        assertEquals(Set.of(), names());
    }

    @Test
    void 따로_연_트랜잭션은_자기_결과를_따른다() {
        var separate = new TransactionTemplate(transactions);
        separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(outer -> {
            write("outer.txt");
            separate.executeWithoutResult(inner -> write("committed.txt"));
            write("outer2.txt");
            throw new IllegalStateException("바깥 실패");
        }));
        assertEquals(Set.of("committed.txt"), names());

        tx.executeWithoutResult(outer -> {
            write("outer.txt");
            separate.executeWithoutResult(inner -> {
                write("rolledBack.txt");
                inner.setRollbackOnly();
            });
        });
        assertEquals(Set.of("committed.txt", "outer.txt"), names());
    }

    @Test
    void 앞_트랜잭션의_파일은_다음_트랜잭션이_롤백돼도_남는다() {
        tx.executeWithoutResult(status -> write("first.txt"));
        tx.executeWithoutResult(status -> {
            write("second.txt");
            status.setRollbackOnly();
        });
        assertEquals(Set.of("first.txt"), names());
    }

    @Test
    void 커밋됐는지_알_수_없으면_지우지_않는다() {
        transactions.commitFailure = new TransactionSystemException("커밋하는 중에 연결이 끊김");
        assertThrows(TransactionSystemException.class, () -> tx.executeWithoutResult(status -> write("a.txt")));
        assertEquals(Set.of("a.txt"), names());
    }

    @Test
    void 하나를_지우지_못해도_나머지는_지우고_원래_예외를_가리지_않는다() {
        store.stuck = "a.txt";
        var failure = new IllegalStateException("DB 오류");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> {
            write("a.txt");
            write("b.txt");
            write("c.txt");
            throw failure;
        })));
        assertEquals(Set.of("a.txt"), names());
    }

    @Test
    void 답하지_않는_저장소는_더_기다리지_않고_다른_저장소의_파일은_지운다() {
        var healthy = new Store();
        store.stuck = "a.txt";
        var files = new ArrayList<StoredFile>();
        for (var name : List.of("a.txt", "b.txt", "c.txt")) {
            store.writeFile(data("x"), dir.toString(), name, false);
            files.add(new StoredFile(store, dir.toString(), name));
        }
        healthy.writeFile(data("x"), dir.toString(), "other.txt", false);
        files.add(new StoredFile(healthy, dir.toString(), "other.txt"));

        S2TransactionalFiles.delete(files, Duration.ofNanos(1));
        assertEquals(List.of("a.txt"), store.deleted, "처음 한 번만 해 본다");
        assertEquals(Set.of("a.txt", "b.txt", "c.txt"), names());
    }

    private long write(String name) {
        return write(name, "x");
    }

    private long write(String name, String text) {
        return S2TransactionalFiles.writeFile(store, data(text), dir.toString(), name);
    }

    private static InputStream data(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static InputStream closing(AtomicBoolean closed) {
        return new ByteArrayInputStream(new byte[1]) {
            @Override
            public void close() {
                closed.set(true);
            }
        };
    }

    private Set<String> names() {
        var names = new TreeSet<String>();
        try (var paths = Files.list(dir)) {
            paths.forEach(path -> names.add(path.getFileName().toString()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return names;
    }

    /** 지우려 한 이름을 적고, {@code stuck} 은 지우지 못하는 저장소 */
    private static final class Store extends S2FileManagerImpl {

        private final List<String> deleted = new ArrayList<>();
        private String stuck;

        @Override
        public void deleteFile(String savePath, String saveName) {
            deleted.add(saveName);
            if (saveName.equals(stuck)) {
                throw new S2RuntimeException("no answer");
            }
            super.deleteFile(savePath, saveName);
        }
    }

    /** DB 없이 Spring 의 실제 커밋·롤백 절차만 돌린다 */
    private static final class TestTransactionManager extends AbstractPlatformTransactionManager {

        private static final long serialVersionUID = 1L;

        private boolean active;
        private RuntimeException commitFailure;

        @Override
        protected Object doGetTransaction() {
            return this;
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return active;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            active = true;
        }

        @Override
        protected Object doSuspend(Object transaction) {
            active = false;
            return this;
        }

        @Override
        protected void doResume(Object transaction, Object suspendedResources) {
            active = true;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (commitFailure != null) {
                throw commitFailure;
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // 되돌릴 DB 가 없다
        }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            active = false;
        }
    }
}
