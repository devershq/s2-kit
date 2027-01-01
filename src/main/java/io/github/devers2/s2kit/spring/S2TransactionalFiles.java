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
package io.github.devers2.s2kit.spring;

import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.devers2.s2kit.file.FileManager;
import io.github.devers2.s2kit.file.S2FileExistsException;
import io.github.devers2.s2kit.support.S2StreamUtil;
import io.github.devers2.s2util.core.S2Util;
import io.github.devers2.s2util.exception.S2RuntimeException;
import io.github.devers2.s2util.log.S2LogManager;
import io.github.devers2.s2util.log.S2Logger;

/**
 * Stores files that follow the current Spring transaction: they stay when it commits and are deleted when it rolls back,
 * so a failed upload leaves no files behind that the database does not know.
 * <pre>{@code
 * @Transactional(rollbackFor = Exception.class) // by default a checked exception such as IOException commits
 * public void upload(List<MultipartFile> uploads) throws IOException {
 *     for (MultipartFile upload : uploads) {
 *         String storedName = S2Uuid.generateUuidV7().toString();
 *         S2TransactionalFiles.writeFile(fileManager, upload.getInputStream(), "/upload/2027", storedName);
 *         fileMapper.insert(storedName, upload.getOriginalFilename());
 *     }
 * } // a rollback, here or in the transaction of the caller, deletes every file stored above
 * }</pre>
 * <ul>
 * <li>Works with every {@link FileManager} (local, SFTP, S3).</li>
 * <li>Writes new files only. An existing file is refused and never touched, because a rollback could not bring its old
 * content back. Give every file its own name (for example a UUID): SFTP cannot tell two writers apart that use the same
 * name at the same moment.</li>
 * <li>Needs a transaction on the calling thread and refuses to write without one, so a file is never left unprotected by
 * mistake. Other threads ({@code @Async}, {@link io.github.devers2.s2kit.file.S2UploadQueue}) have none.</li>
 * <li>Deletes only when the rollback is certain. When the outcome is unknown (for example the connection is lost during
 * the commit), the files are kept and their paths are logged, because the database may refer to them.</li>
 * <li>Files are deleted on the calling thread before the exception reaches the caller. A file that cannot be deleted is
 * logged with its path and does not hide the original exception. Once a store has kept the thread waiting in vain for a
 * few seconds, its remaining files are only logged, so an outage does not hold the request and its database connection
 * for one timeout per file.</li>
 * <li>The database connection stays in use while a file is sent. Send large files through
 * {@link io.github.devers2.s2kit.file.S2UploadQueue} instead.</li>
 * </ul>
 * A file can still stay behind when the process is killed before the rollback, when the connection to the store is lost in
 * the middle of a write (the file of that write), and when only a savepoint is rolled back ({@code Propagation.NESTED})
 * inside a transaction that commits.
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 지금의 Spring 트랜잭션을 따라가는 파일을 저장합니다. 커밋되면 남고 롤백되면 지워지므로, 실패한 업로드가 DB 에 기록이 없는 파일을 남기지
 * 않습니다.
 * <ul>
 * <li>모든 {@link FileManager}(로컬, SFTP, S3)에 쓸 수 있습니다.</li>
 * <li>새 파일만 씁니다. 이미 있는 파일은 거절하고 건드리지 않습니다 — 롤백해도 옛 내용을 되살릴 수 없기 때문입니다. 파일마다 다른
 * 이름(UUID 등)을 주십시오. 같은 이름을 같은 순간에 쓰면 SFTP 는 누가 쓴 파일인지 구별하지 못합니다.</li>
 * <li>호출한 스레드에 트랜잭션이 있어야 하며, 없으면 쓰지 않고 거절합니다 — 실수로 보호받지 못하는 파일이 생기지 않습니다. 다른
 * 스레드({@code @Async}, {@link io.github.devers2.s2kit.file.S2UploadQueue})에는 트랜잭션이 없습니다.</li>
 * <li>롤백이 확실할 때만 지웁니다. 결과를 알 수 없으면(커밋하는 중에 연결이 끊기는 등) DB 가 가리키는 파일일 수 있으므로 지우지 않고 경로를
 * 로그에 남깁니다.</li>
 * <li>호출한 스레드에서, 예외가 호출자에게 가기 전에 지웁니다. 지우지 못한 파일은 경로를 로그에 남기며 원래 예외를 가리지 않습니다. 저장소가
 * 답하지 않아 몇 초를 헛되이 기다렸으면 그 저장소의 나머지 파일은 로그만 남깁니다 — 장애 때 파일 수만큼 시간 초과를 기다리며 요청과 DB 연결을
 * 붙들지 않습니다.</li>
 * <li>파일을 보내는 동안 DB 연결을 붙듭니다. 큰 파일은 {@link io.github.devers2.s2kit.file.S2UploadQueue} 로 보내십시오.</li>
 * </ul>
 * 그래도 파일이 남을 수 있는 때: 롤백 전에 프로세스가 강제로 끝났을 때, 쓰는 도중에 저장소 연결이 끊겼을 때(쓰던 그 파일), 커밋되는 트랜잭션
 * 안에서 저장점까지만 롤백됐을 때({@code Propagation.NESTED}).
 *
 * @author devers2
 */
public final class S2TransactionalFiles {

    private static final S2Logger logger = S2LogManager.getLogger(S2TransactionalFiles.class);

    /*
     * 지우지 못한 채 기다린 시간의 합이 이만큼 된 저장소는 답하지 않는 것으로 본다. 저장소 장애로 업로드가 실패해 롤백되는 일이 많은데,
     * 그때는 지우기도 파일마다 연결 제한 시간(SFTP 30초 등)을 다 기다린다.
     */
    private static final Duration MAX_FAILED_WAIT = Duration.ofSeconds(5);

    private S2TransactionalFiles() {
    }

    /**
     * Stores a new file, and deletes it again if the current transaction rolls back.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 새 파일을 저장하고, 지금의 트랜잭션이 롤백되면 다시 지웁니다.
     * @param fileManager File manager that stores the file | 파일을 저장할 파일 관리자
     * @param fileData    Data to store; always closed by this method | 저장할 데이터 (실패해도 이 메서드가 닫음)
     * @param savePath    Directory to store in | 저장 경로
     * @param saveName    File name, which cannot leave {@code savePath} | 파일명 (저장 경로를 벗어날 수 없음)
     * @return Stored size in bytes | 저장된 크기 (바이트)
     * @throws IllegalStateException There is no active transaction on this thread; nothing is written | 이 스레드에 진행 중인
     *                               트랜잭션이 없을 때 (아무것도 쓰지 않음)
     * @throws S2FileExistsException A file with the same name exists; it is left as it is | 같은 이름의 파일이 있을 때 (그 파일은 그대로 둠)
     * @throws S2RuntimeException    The path is invalid or the write failed | 경로가 잘못됐거나 쓰기에 실패했을 때
     */
    public static long writeFile(FileManager fileManager, InputStream fileData, String savePath, String saveName) {
        RollbackCleanup cleanup;
        try {
            Objects.requireNonNull(fileManager, "fileManager");
            cleanup = RollbackCleanup.ofCurrentTransaction();
        } catch (RuntimeException e) {
            S2StreamUtil.closeStream(fileData); // 쓰기 전에 거절해도 FileManager.writeFile 처럼 닫는다
            throw e;
        }
        // 덮어쓰기 여부를 꼭 넘긴다 — 인자 3개짜리를 덮어쓰기로 바꿔 둔 구현이 있다
        var size = fileManager.writeFile(fileData, savePath, saveName, false);
        // 다 쓴 뒤에만 지울 목록에 넣는다 — 실패했다면 그 이름의 파일은 남의 것일 수 있다
        cleanup.files.add(new StoredFile(fileManager, savePath, saveName));
        return size;
    }

    /** 지우지 못한 파일은 로그에 남기고 계속한다. 답하지 않는 저장소의 나머지 파일은 시도하지 않는다 */
    static void delete(List<StoredFile> files, Duration maxFailedWait) {
        var failedNanos = new IdentityHashMap<FileManager, Long>();
        var skipped = new ArrayList<StoredFile>();
        for (var file : files) {
            if (failedNanos.getOrDefault(file.fileManager(), 0L) >= maxFailedWait.toNanos()) {
                skipped.add(file);
                continue;
            }
            var startedAt = System.nanoTime();
            try {
                file.fileManager().deleteFile(file.savePath(), file.saveName());
            } catch (RuntimeException e) {
                failedNanos.merge(file.fileManager(), System.nanoTime() - startedAt, Long::sum);
                if (S2Util.isKorean()) {
                    logger.warn("롤백된 트랜잭션이 저장한 파일을 지우지 못했습니다. 직접 지우십시오: {}", file, e);
                } else {
                    logger.warn("Cannot delete a file stored by a rolled back transaction. Delete it by hand: {}", file, e);
                }
            }
        }
        if (!skipped.isEmpty()) {
            if (S2Util.isKorean()) {
                logger.warn("저장소가 답하지 않아, 롤백된 트랜잭션이 저장한 나머지 파일은 지우지 않았습니다. 직접 지우십시오: {}", skipped);
            } else {
                logger.warn("The store does not answer, so the remaining files of a rolled back transaction were not deleted. Delete them by hand: {}",
                        skipped);
            }
        }
    }

    /** 저장한 파일. {@code toString} 은 로그에 적는 경로 */
    record StoredFile(FileManager fileManager, String savePath, String saveName) {

        @Override
        public String toString() {
            return savePath + "/" + saveName;
        }
    }

    /** 트랜잭션마다 하나씩 두고, 그 트랜잭션이 저장한 파일을 모아 롤백되면 지운다 */
    private static final class RollbackCleanup implements TransactionSynchronization {

        private final List<StoredFile> files = new ArrayList<>();

        static RollbackCleanup ofCurrentTransaction() {
            // 동기화만 켜진 "빈" 트랜잭션(Propagation.SUPPORTS 등)도 거절한다 — SQL 은 하나씩 커밋되는데 예외가 나면 롤백됐다고 알려 온다
            if (!TransactionSynchronizationManager.isSynchronizationActive()
                    || !TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new IllegalStateException("No Spring transaction is active on this thread, so the file could not be deleted on a rollback. "
                        + "Call this inside @Transactional or TransactionTemplate, or use FileManager.writeFile for a file that always stays");
            }
            for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                if (synchronization instanceof RollbackCleanup cleanup) {
                    return cleanup;
                }
            }
            var cleanup = new RollbackCleanup();
            TransactionSynchronizationManager.registerSynchronization(cleanup);
            return cleanup;
        }

        @Override
        public void afterCompletion(int status) {
            if (status == STATUS_ROLLED_BACK) {
                delete(files, MAX_FAILED_WAIT);
            } else if (status != STATUS_COMMITTED && !files.isEmpty()) {
                if (S2Util.isKorean()) {
                    logger.warn("트랜잭션이 커밋됐는지 알 수 없어 저장한 파일을 지우지 않았습니다. DB 에 기록이 없는 파일이면 직접 지우십시오: {}", files);
                } else {
                    logger.warn("Cannot tell whether the transaction was committed, so its files are kept. Delete those the database does not know: {}",
                            files);
                }
            }
        }
    }

}
