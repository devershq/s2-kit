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
package io.github.devers2.s2kit.file;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import com.jcraft.jsch.AgentIdentityRepository;
import com.jcraft.jsch.AgentProxyException;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.SSHAgentConnector;
import com.jcraft.jsch.Session;

import org.apache.commons.pool2.PooledObject;
import org.apache.commons.pool2.PooledObjectFactory;
import org.apache.commons.pool2.impl.AbandonedConfig;
import org.apache.commons.pool2.impl.DefaultPooledObject;
import org.apache.commons.pool2.impl.GenericObjectPool;

import io.github.devers2.s2util.core.S2Util;
import io.github.devers2.s2util.core.S2ThreadUtil;
import io.github.devers2.s2util.log.S2LogManager;
import io.github.devers2.s2util.log.S2Logger;

/**
 * s2's utilities
 *
 * @author devers2
 * @version 1.0
 * @since 2020. 07. 08.
 */
public class JschSessionFactory {

    private static final S2Logger logger = S2LogManager.getLogger(JschSessionFactory.class);

    /*
     * 세션 풀 유지/정비 관련 상수
     * - EVICTION_RUN_INTERVAL_MILLIS: 유휴 객체 정비 주기 (밀리초)
     * - IDLE_EVICT_MILLIS: 사용하지 않은 유휴 세션의 최대 보관 시간 (밀리초)
     * - ABANDONED_TIMEOUT_SECONDS: 반납되지 않은(대여 상태로 방치된) 세션 강제 회수 시간 (초)
     *
     * ABANDONED_TIMEOUT_SECONDS 는 "빌린 시점 이후 경과 시간" 기준이라(commons-pool2 가
     * TrackedUse 를 구현하지 않는 Session 객체의 실제 활동 여부는 알 수 없음), 정상적으로 오래
     * 걸리는 작업까지 방치로 오판할 수 있다. 전송이 이어지는 동안에는 markInUse() 로 이 시간을 다시 재게 한다. 그리고 S2SftpFileManagerImpl 쪽에 "마지막 활동
     * (read()/count() 콜백) 이후 idle 시간" 기준의 정밀한 워치독을 별도로 두어 업/다운로드
     * 전송 구간을 우선 감시하고, 이 값은 그 워치독이 커버하지 못하는 범위(전송 전후의 다른
     * 블로킹 SFTP 호출이 멈추는 등, 극히 드문 경우)를 위한 최후의 안전망으로만 아주 길게 잡는다.
     */
    private static final long EVICTION_RUN_INTERVAL_MILLIS = 60_000L; // 1분
    private static final long IDLE_EVICT_MILLIS = 30L * 60_000L; // 30분
    /*
     * 최소 유지 수(sessionMinIdle)보다 많은 유휴 세션을 닫는 시간. SFTP 서버는 연결마다 프로세스를 띄우므로, 몰렸을 때 늘어난 연결을
     * 오래 붙잡지 않는다. 시스템 프로퍼티로 바꿀 수 있다: -Ds2.sftp.idleTimeoutMs=600000
     */
    private final long excessIdleEvictMillis = Math.max(1L, Long.getLong("s2.sftp.idleTimeoutMs", 5 * 60_000L));
    private static final int ABANDONED_TIMEOUT_SECONDS = 2 * 60 * 60; // 2시간 (최후의 안전망)

    /*
     * ── 기본값 기준: 일반 운영 서버 ──
     *   SFTP 서버 4 vCPU / 8GB RAM / 1Gbps, 앱 서버 2대, OpenSSH 기본 설정(MaxStartups 10:30:100) 그대로.
     *   이 기준에서 서버 설정을 바꾸지 않아도 연결이 끊기거나 서버가 무리하지 않도록 잡았다.
     *   - 최대 세션 64: 상한일 뿐이고 연결은 필요할 때만 열며 최소 유지 수를 넘는 것은 5분 쓰지 않으면 닫는다. 작은 파일이면 초당 200건 안팎을 처리한다.
     *     앱 2대 × 64 = 연결 128개 — sshd 메모리보다 디스크·대역폭과 계정 프로세스 한도(ulimit)가 먼저 한계가 된다.
     *   - 최소 유지 8: 배포 직후 첫 요청이 연결 맺기를 기다리지 않을 만큼만 미리 연다.
     *   - 동시 신규 연결 4: 앱 2대 × 4 = 8 < MaxStartups 첫 값 10 → 서버가 인증 전 연결을 무작위로 끊지 않는다.
     *
     * ── 상황별 조절 (자세한 것은 SFTP-GUIDE.ko.md) ──
     *   - 대기 실패("최대 재시도 횟수 초과")가 잦고 서버 CPU·디스크·대역폭에 여유가 있다 → sessionMaxTotal 을 올린다 (64 → 128).
     *   - 큰 파일·일괄 업로드로 대기 실패가 난다 → 풀을 키우지 말고 S2UploadQueue 로 동시 전송 수를 묶는다 (대역폭이 한계라 풀을
     *     키워도 한 건씩 더 느려질 뿐이다).
     *   - 배포 직후 첫 요청이 느리다 → sessionMinIdle 을 올린다 (평소 동시 사용량 정도).
     *   - 앱 서버가 3대 이상이다 → 서버 MaxStartups 첫 값 > (앱 서버 수 × 동시 신규 연결)로 올리거나 -Ds2.sftp.maxConcurrentConnects 를 낮춘다.
     *   - SFTP 서버가 작거나(2 vCPU / 4GB) 다른 서비스와 함께 쓴다 → sessionMaxTotal 32, sessionMinIdle 4 로 낮춘다.
     *   - 서버가 멀거나 느려 연결이 자주 시간 초과된다 → -Ds2.sftp.connectTimeoutMs 를 늘린다 (기본 15초).
     */
    /* 최대 세션 수 기본값 */
    private final int DEFAULT_SESSION_MAX_TOTAL = 64;
    /* 최소 유지 세션 수 기본값 */
    private final int DEFAULT_SESSION_MIN_IDLE = 8;
    /* 세션 획득 대기 시간 기본값 (30초) */
    private final int DEFAULT_SESSION_MAX_WAIT_MILLIS = 30_000;

    private final String host;
    private final int port;
    private final String username;
    /* privateKey 파일 경로 */
    private final String privateKeyPath;
    /* privateKey 비밀번호 (있는 경우) */
    private final String passphrase;
    /* 비밀번호 (privateKeyPath 가 없거나 그 키를 쓸 수 없는 경우 사용) */
    private final String password;
    /* known_hosts 파일 경로 (null: ~/.ssh/known_hosts) */
    private final String knownHostsPath;
    /* ssh-agent 소켓 경로 — null 이면 환경 변수 SSH_AUTH_SOCK (환경 변수를 바꿀 수 없는 시험에서만 정함) */
    static volatile String sshAuthSock;
    /* 호스트 키 검증 생략 여부 (true: 중간자 공격에 노출됨) */
    private final boolean allowUnknownHosts;

    // getSession()/returnSession() 등 동기화 없이 읽는 스레드에 forceResetPool()의 재할당이
    // 즉시 보이도록 volatile 로 선언한다 (JMM 가시성 보장 없이는 스레드가 이미 close() 된
    // 이전 풀을 임의의 시간 동안 계속 바라볼 수 있음).
    private volatile GenericObjectPool<Session> sessionPool;

    // forceResetPool() 에서 재사용하기 위해 실제 적용된 풀 크기를 보관한다.
    // (하드코딩된 DEFAULT_* 를 다시 쓰면 사용자가 지정한 커스텀 크기가 재초기화 때마다 유실된다)
    private final int sessionMaxTotal;
    private final int sessionMinIdle;

    // 짧은 시간 내 중복 강제 초기화(thundering herd) 방지: 여러 스레드가 동시에 풀 고갈을
    // 감지해 forceResetPool()을 호출해도, synchronized 로 직렬화된 후속 호출은 직전 호출이
    // 방금 새로 만든 풀을 불필요하게 다시 파괴하지 않도록 최소 간격 내에서는 건너뛴다.
    private static final long MIN_RESET_INTERVAL_MILLIS = 5_000L;
    private volatile long lastPoolResetAtMillis = 0L;

    /* 세션 풀에서 사용 가능한 세션을 기다리는 최대 시간 */
    private final Integer sessionMaxWaitMillis;

    /*
     * 새 연결을 맺는(연결·인증) 제한 시간. 빈 세션을 기다리는 시간(sessionMaxWaitMillis)과 따로 둔다 — 사람이 몰린 것은 기다리면 풀리지만
     * 답하지 않는 서버는 기다려도 소용없고, 재시도까지 해 그 세 배를 기다리게 된다. 기본값은 15초이고 sessionMaxWaitMillis 가 더 짧으면 그 값.
     * 시스템 프로퍼티로 바꿀 수 있다: -Ds2.sftp.connectTimeoutMs=30000
     */
    private static final int DEFAULT_CONNECT_TIMEOUT_MILLIS = 15_000;
    private final int connectTimeoutMillis;

    private static final int MAX_RETRY_COUNT = 3;

    /* 서버 연결 유지 확인 간격 (밀리초) */
    private static final int SERVER_ALIVE_INTERVAL_MILLIS = 60_000;
    /* 연결 유지 확인 실패 허용 횟수 */
    private static final int SERVER_ALIVE_COUNT_MAX = 3;

    /*
     * 동시에 진행하는 신규 SSH 연결(핸드셰이크·인증) 수 상한 기본값. 시스템 프로퍼티로 바꿀 수 있다: -Ds2.sftp.maxConcurrentConnects=4
     * - 대량 요청이 몰리거나 배포 직후 풀이 비어 있으면 수십 개의 연결을 한꺼번에 열게 되는데, OpenSSH 는 인증 전 연결이
     *   MaxStartups(기본 10:30:100)의 첫 값(10)을 넘으면 무작위로 끊는다. 앱 한 대가 그 값보다 적게 열도록 줄 세운다.
     * - 같은 SFTP 서버를 여러 앱 서버가 함께 쓰면 (앱 서버 수 × 이 값)이 MaxStartups 첫 값보다 작도록 낮추거나 서버 값을 올린다.
     */
    private static final int DEFAULT_MAX_CONCURRENT_CONNECTS = 4;
    private final Semaphore connectPermits;
    private final int maxConcurrentConnects;

    /* 지금 맺고 있는 새 연결 수. 풀은 다 맺은 뒤에야 사용 중으로 센다 */
    private final AtomicInteger connecting = new AtomicInteger();
    /* 연결 맺기가 끝나거나 세션이 돌아온 횟수. 위 수나 풀의 사용 중 수가 줄기 전에 올린다 — 줄어든 것을 본 쪽은 이 값이 바뀐 것도 보게 된다 */
    private final AtomicLong moves = new AtomicLong();

    /* close() 이후에는 풀을 다시 만들지 않고 즉시 실패한다 */
    private volatile boolean closed = false;

    /**
     * 빌려준 세션이 어느 풀의 것인지. 풀을 다시 만든 뒤에 돌아온 세션은 지금 풀이 아니라 빌린 풀에 돌려줘야 연결이 닫힌다
     * (방치 회수를 켠 풀은 모르는 객체의 반납을 예외 없이 무시함). 풀이 세션을 붙들므로 풀은 약하게 참조한다.
     */
    private final Map<Session, WeakReference<GenericObjectPool<Session>>> owners = Collections
            .synchronizedMap(new WeakHashMap<>());

    /* 마지막으로 경고한 개인키 문제 — 새 연결마다 같은 경고가 쌓이지 않게 처음과 까닭이 바뀔 때만 남긴다 (키를 다시 쓸 수 있게 되면 비움) */
    private final AtomicReference<String> lastKeyProblem = new AtomicReference<>();

    /**
     * 기본 풀 크기로 생성한다. 호스트 키는 {@code ~/.ssh/known_hosts}로 검증한다.
     *
     * @param host           sftp host
     * @param port           sftp port
     * @param username       sftp username
     * @param privateKeyPath sftp private key path
     * @param passphrase     sftp private key passphrase
     * @param password       sftp password
     */
    public JschSessionFactory(String host, int port, String username, String privateKeyPath, String passphrase,
            String password) {
        this(host, port, username, privateKeyPath, passphrase, password, null, null, null, null, false);
    }

    /**
     * 호스트 키는 {@code ~/.ssh/known_hosts}로 검증한다.
     *
     * @param host                 sftp host
     * @param port                 sftp port
     * @param username             sftp username
     * @param privateKeyPath       sftp private key path
     * @param passphrase           sftp private key passphrase
     * @param password             sftp password
     * @param sessionMaxTotal      세션 풀의 최대 세션 수 (기본값 64)
     * @param sessionMinIdle       세션 풀에 유휴 상태로 유지할 최소 세션 수 (기본값 8)
     * @param sessionMaxWaitMillis 세션 풀에서 사용 가능한 세션을 기다리는 최대 시간
     */
    public JschSessionFactory(String host, int port, String username, String privateKeyPath,
            String passphrase, String password, Integer sessionMaxTotal, Integer sessionMinIdle,
            Integer sessionMaxWaitMillis) {
        this(host, port, username, privateKeyPath, passphrase, password, sessionMaxTotal, sessionMinIdle,
                sessionMaxWaitMillis, null, false);
    }

    /**
     * 동시 신규 연결 수는 시스템 프로퍼티 {@code s2.sftp.maxConcurrentConnects}(없으면 4)를 쓴다.
     * @see #JschSessionFactory(String, int, String, String, String, String, Integer, Integer, Integer, String, boolean, Integer)
     */
    public JschSessionFactory(String host, int port, String username, String privateKeyPath,
            String passphrase, String password, Integer sessionMaxTotal, Integer sessionMinIdle,
            Integer sessionMaxWaitMillis, String knownHostsPath, boolean allowUnknownHosts) {
        this(host, port, username, privateKeyPath, passphrase, password, sessionMaxTotal, sessionMinIdle,
                sessionMaxWaitMillis, knownHostsPath, allowUnknownHosts, null);
    }

    /**
     * @param host                 sftp host
     * @param port                 sftp port
     * @param username             sftp username
     * @param privateKeyPath       sftp private key path. 비었거나 그 파일을 키로 읽지 못하면 password, password 도 null 이면
     *                             ssh-agent({@code SSH_AUTH_SOCK})의 키로 인증한다 — 셋 다 없으면 연결할 때
     *                             {@link SshAgentUnavailableException}
     * @param passphrase           sftp private key passphrase
     * @param password             sftp password
     * @param sessionMaxTotal      세션 풀의 최대 세션 수 (기본값 64)
     * @param sessionMinIdle       세션 풀에 유휴 상태로 유지할 최소 세션 수 (기본값 8)
     * @param sessionMaxWaitMillis 세션 풀에서 사용 가능한 세션을 기다리는 최대 시간
     * @param knownHostsPath       호스트 키를 검증할 known_hosts 파일 경로 (null: {@code ~/.ssh/known_hosts}).
     *                             예: {@code ssh-keyscan -p 22 sftp.example.com >> /etc/ssh/known_hosts_sftp}
     * @param allowUnknownHosts    true 이면 {@code knownHostsPath}가 없을 때 호스트 키를 검증하지 않는다. 중간자 공격(MITM)에
     *                             노출되므로 신뢰할 수 있는 사설망에서만 명시적으로 켠다. {@code knownHostsPath}가 있으면 무시된다.
     * @param maxConcurrentConnects 동시에 진행할 신규 연결(핸드셰이크·인증) 수. null 이면 시스템 프로퍼티
     *                             {@code s2.sftp.maxConcurrentConnects}, 그것도 없으면 4. 같은 JVM 에서 SFTP 서버마다 다르게
     *                             줄 때 쓴다 (그 서버의 {@code MaxStartups} 첫 값 &gt; 앱 서버 수 × 이 값)
     * @apiNote 호스트 키 검증은 기본적으로 켜져 있다(fail-closed). known_hosts 에 서버 키가 없으면 연결이 거부된다.
     *          <p>
     *          신규 연결은 기본적으로 동시에 최대 4개만 진행한다. 상황별 조절은 SFTP-GUIDE.ko.md, 서버 sshd_config 권장값은
     *          {@link io.github.devers2.s2kit.file.impl.S2SftpFileManagerImpl#S2SftpFileManagerImpl(String, int, String, String, String, String, Integer, Integer, Integer)}
     *          참고.
     */
    public JschSessionFactory(String host, int port, String username, String privateKeyPath,
            String passphrase, String password, Integer sessionMaxTotal, Integer sessionMinIdle,
            Integer sessionMaxWaitMillis, String knownHostsPath, boolean allowUnknownHosts,
            Integer maxConcurrentConnects) {
        this.host = host;
        this.port = port;
        this.username = username;
        this.privateKeyPath = privateKeyPath;
        this.passphrase = passphrase;
        this.password = password;
        this.knownHostsPath = knownHostsPath;
        this.allowUnknownHosts = allowUnknownHosts;
        if (allowUnknownHosts && (knownHostsPath == null || knownHostsPath.isBlank())) {
            if (S2Util.isKorean()) {
                logger.warn("SFTP 호스트 키 검증이 꺼져 있습니다(allowUnknownHosts=true). 중간자 공격에 노출될 수 있습니다: {}:{}", host, port);
            } else {
                logger.warn("SFTP host key checking is off (allowUnknownHosts=true); connections are open to man-in-the-middle attacks: {}:{}", host, port);
            }
        }

        this.sessionMaxTotal = sessionMaxTotal != null ? sessionMaxTotal : DEFAULT_SESSION_MAX_TOTAL;
        this.sessionMinIdle = sessionMinIdle != null ? sessionMinIdle : DEFAULT_SESSION_MIN_IDLE;
        sessionPool = createSessionPool(this.sessionMaxTotal, this.sessionMinIdle);

        this.sessionMaxWaitMillis = sessionMaxWaitMillis != null ? sessionMaxWaitMillis
                : DEFAULT_SESSION_MAX_WAIT_MILLIS;
        // 0 은 JSch 에서 제한 없음이라 쓰지 않는다
        this.connectTimeoutMillis = Math.max(1, Integer.getInteger("s2.sftp.connectTimeoutMs",
                Math.min(DEFAULT_CONNECT_TIMEOUT_MILLIS, this.sessionMaxWaitMillis)));

        // 우선순위: 생성자 인자 > 시스템 프로퍼티 > 기본값
        var connects = DEFAULT_MAX_CONCURRENT_CONNECTS;
        var prop = System.getProperty("s2.sftp.maxConcurrentConnects");
        if (maxConcurrentConnects != null) {
            if (maxConcurrentConnects < 1) {
                throw new IllegalArgumentException("maxConcurrentConnects must be at least 1: " + maxConcurrentConnects);
            }
            connects = maxConcurrentConnects;
        } else if (prop != null) {
            try {
                connects = Math.max(1, Integer.parseInt(prop.trim()));
            } catch (NumberFormatException e) {
                if (S2Util.isKorean()) {
                    logger.warn("s2.sftp.maxConcurrentConnects 값을 읽지 못해 기본값 {} 을 씁니다: {}", DEFAULT_MAX_CONCURRENT_CONNECTS, prop);
                } else {
                    logger.warn("Cannot read s2.sftp.maxConcurrentConnects; using the default {}: {}", DEFAULT_MAX_CONCURRENT_CONNECTS, prop);
                }
            }
        }
        this.maxConcurrentConnects = connects;
        this.connectPermits = new Semaphore(connects, true);

        prewarm(sessionPool);
    }

    /**
     * 최소 유휴 세션(sessionMinIdle)만큼 미리 연결해 둔다. 그대로 두면 풀 정비가 처음 돌 때(약 1분 뒤)에야 채워져, 배포 직후 몰린
     * 요청이 연결 맺기를 기다린다. 백그라운드에서 하므로 생성자는 기다리지 않고, SFTP 서버가 꺼져 있어도 앱 기동이 실패하지 않는다
     * (실패는 기록만 하고, 이후 요청 때 다시 연결한다).
     */
    private void prewarm(GenericObjectPool<Session> pool) {
        if (sessionMinIdle <= 0) {
            return;
        }
        Runnable task = () -> {
            try {
                pool.preparePool();
                if (S2Util.isKorean()) {
                    logger.info("SFTP 세션을 미리 열었습니다: {}:{} [{}]", host, port, getPoolStatus());
                } else {
                    logger.info("Opened SFTP sessions in advance: {}:{} [{}]", host, port, getPoolStatus());
                }
            } catch (Exception e) {
                if (!closed) {
                    if (S2Util.isKorean()) {
                        logger.warn("SFTP 세션을 미리 열지 못했습니다 (요청 때 다시 연결함): {}:{} - {}", host, port, e.toString());
                    } else {
                        logger.warn("Cannot open SFTP sessions in advance (will connect on request): {}:{} - {}", host, port, e.toString());
                    }
                }
            }
        };
        try {
            S2ThreadUtil.getCommonExecutor().execute(task);
        } catch (RejectedExecutionException e) {
            if (S2Util.isKorean()) {
                logger.debug("미리 열기를 건너뜁니다 (실행기가 받지 않음): {}", e.getMessage());
            } else {
                logger.debug("Skipping opening sessions in advance (executor refused): {}", e.getMessage());
            }
        }
    }

    /**
     * 동시 신규 연결 수 상한 안에서 연결한다. 차례를 sessionMaxWaitMillis 안에 얻지 못하면 실패한다.
     */
    private void connectLimited(Session session) throws Exception {
        if (!connectPermits.tryAcquire(sessionMaxWaitMillis, TimeUnit.MILLISECONDS)) {
            throw new IllegalStateException("Too many SFTP connections are opening at once (limit " + maxConcurrentConnects
                    + "); no turn within " + sessionMaxWaitMillis + "ms");
        }
        try {
            session.connect(connectTimeoutMillis); // SFTP 연결 타임아웃
        } finally {
            connectPermits.release();
        }
    }

    /**
     * 세션 풀을 생성하고 공통 설정(검증/정비/방치 세션 회수 정책)을 적용한다.
     * 두 생성자와 forceResetPool() 이 동일한 설정을 공유한다.
     */
    private GenericObjectPool<Session> createSessionPool(int maxTotal, int minIdle) {
        var pool = new GenericObjectPool<>(new SessionFactory());
        pool.setMaxTotal(maxTotal);
        pool.setMinIdle(minIdle);
        pool.setMaxIdle(maxTotal);

        // 세션 풀 검증/정비 설정
        pool.setTestOnBorrow(true); // 대여 시 검증
        pool.setTestOnReturn(true); // 반환 시 검증
        pool.setTestWhileIdle(true); // 유휴 상태일 때 검증
        pool.setDurationBetweenEvictionRuns(Duration.ofMillis(EVICTION_RUN_INTERVAL_MILLIS)); // 주기적 유휴 검사
        pool.setSoftMinEvictableIdleDuration(Duration.ofMillis(excessIdleEvictMillis)); // 최소 유지 수를 넘는 유휴 세션 제거
        pool.setMinEvictableIdleDuration(Duration.ofMillis(Math.max(IDLE_EVICT_MILLIS, excessIdleEvictMillis))); // 오래된 유휴 세션 제거
        pool.setNumTestsPerEvictionRun(-1); // 정비 때마다 유휴 세션을 모두 본다 (기본값 3개씩이면 64개를 줄이는 데 20분이 더 걸림)
        pool.setBlockWhenExhausted(true); // 풀이 가득 찼을 때 블록킹
        pool.setTestOnCreate(true); // 객체 생성 시 검증

        // 반납되지 않은(대여 중 방치) 세션 회수 설정
        var abandonedConfig = new AbandonedConfig();
        abandonedConfig.setRemoveAbandonedOnMaintenance(true);
        abandonedConfig.setRemoveAbandonedTimeout(Duration.ofSeconds(ABANDONED_TIMEOUT_SECONDS));
        // 빌리는 시점에도 방치(대여 상태) 세션 회수 활성화
        // - ABANDONED_TIMEOUT_SECONDS 초과한 세션만 회수 대상
        // - 장시간 홀드 중인 작업은 강제 종료되어 I/O 실패가 발생할 수 있으므로 운영 모니터링 권장
        abandonedConfig.setRemoveAbandonedOnBorrow(true);
        abandonedConfig.setUseUsageTracking(true); // markInUse() 가 마지막 사용 시각을 고칠 수 있게 한다
        pool.setAbandonedConfig(abandonedConfig);

        return pool;
    }

    private class SessionFactory implements PooledObjectFactory<Session> {
        @Override
        public boolean validateObject(PooledObject<Session> p) {
            var session = p.getObject();
            if (!session.isConnected()) {
                return false;
            }
            try {
                // 실제 연결 상태 확인을 위한 더 강력한 검증
                session.sendKeepAliveMsg();
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @Override
        public void activateObject(PooledObject<Session> p) throws Exception {
            // 끊긴 세션을 여기서 다시 연결하지 않는다: 이어지는 검증(testOnBorrow)이 버리고 필요한 만큼만 새로 만든다.
            // 다시 연결하면 서버가 재시작된 뒤 쌓여 있던 끊긴 세션마다 실패하는 연결을 하나씩 시도하게 된다.
        }

        @Override
        public void destroyObject(PooledObject<Session> p) throws Exception {
            var session = p.getObject();
            if (session.isConnected()) {
                session.disconnect();
            }
        }

        @Override
        public PooledObject<Session> makeObject() throws Exception {
            var jsch = new JSch();
            var session = jsch.getSession(username, host, port);
            // ConnectTimeout·ServerAlive* 는 setConfig 로 넘기면 무시된다(JSch 는 OpenSSH 설정 파일에서만 읽음).
            // 연결 제한 시간은 connect(timeout) 인자로, 연결 유지 확인은 전용 setter 로 지정한다.
            session.setServerAliveInterval(SERVER_ALIVE_INTERVAL_MILLIS); // 서버 연결 유지 확인 간격 (60초)
            session.setServerAliveCountMax(SERVER_ALIVE_COUNT_MAX); // 연결 유지 실패 허용 횟수

            configureAuthentication(jsch, session);
            configureHostKeyChecking(jsch, session);
            connecting.incrementAndGet();
            try {
                connectLimited(session);
            } finally {
                moves.incrementAndGet();
                connecting.decrementAndGet();
            }
            return new DefaultPooledObject<>(session);
        }

        /**
         * Picks how to log in: private key file, then password, then ssh-agent | 인증 수단 고르기: 개인키 파일 → 비밀번호 → ssh-agent
         * <p>
         * 개인키 경로가 없거나, 있어도 그 파일을 키로 읽지 못하면(없음·권한·형식·암호 틀림) 비밀번호를, 그것도 없으면 ssh-agent
         * ({@code SSH_AUTH_SOCK})가 가진 키를 쓴다. 셋 다 없으면 연결을 시도하지 않고 {@link SshAgentUnavailableException} 을 던진다 —
         * 다시 해도 같으므로 {@link #getSession()} 은 재시도하지 않고 바로 알린다.
         * 연결을 새로 만들 때마다 다시 고르므로, 나중에 키 파일을 두거나 에이전트에 키를 넣으면(예: {@code ssh-add}) 앱을 다시 띄우지 않아도
         * 다음 연결부터 된다.
         */
        private void configureAuthentication(JSch jsch, Session session) throws Exception {
            var keyProblem = addPrivateKey(jsch);
            if (keyProblem == null) {
                return;
            }
            if (password != null) {
                // 비밀값은 바이트로 넘기고(String 오버로드는 deprecated) 쓴 뒤 지운다 (Session 이 사본을 보관함)
                var secret = password.getBytes(StandardCharsets.UTF_8);
                session.setPassword(secret);
                Arrays.fill(secret, (byte) 0);
                return;
            }
            useSshAgent(jsch, keyProblem);
        }

        /**
         * Adds the private key file; returns null when added, otherwise why not | 개인키 파일을 더함 — 더했으면 null, 아니면 그 까닭
         * <p>
         * 키를 쓸 수 없다는 WARN 은 처음과 까닭이 바뀔 때만 남긴다(연결마다 다시 확인하지만 로그는 쌓지 않음). 키를 다시 쓸 수 있게 되면
         * 잊으므로, 나중에 또 문제가 생기면 다시 남긴다.
         */
        private String addPrivateKey(JSch jsch) {
            if (privateKeyPath == null || privateKeyPath.isBlank()) {
                return "no private key path";
            }
            // 암호는 바이트로 넘기고 쓴 뒤 지운다 (JSch 가 내부에서 하던 방식과 동일)
            var secret = passphrase != null ? passphrase.getBytes(StandardCharsets.UTF_8) : null;
            try {
                jsch.addIdentity(privateKeyPath, secret);
                lastKeyProblem.set(null);
                return null;
            } catch (JSchException e) {
                var problem = "private key " + privateKeyPath + " is not usable (" + e.getMessage() + ")";
                // 동시에 연결을 맺는 스레드 중 하나만 남기도록 바꾸기와 비교를 한 번에 한다
                if (problem.equals(lastKeyProblem.getAndSet(problem))) {
                    return problem;
                }
                if (S2Util.isKorean()) {
                    logger.warn("SFTP 개인키를 쓸 수 없어 다른 인증 수단을 씁니다: {}@{}:{} - {}", username, host, port, problem);
                } else {
                    logger.warn("Cannot use the SFTP private key, trying other credentials: {}@{}:{} - {}", username, host, port, problem);
                }
                return problem;
            } finally {
                if (secret != null) {
                    Arrays.fill(secret, (byte) 0);
                }
            }
        }

        /**
         * Logs in with the keys held by ssh-agent | ssh-agent 가 가진 키로 인증
         *
         * @param keyProblem why the private key file was not used (goes into the error) | 개인키 파일을 쓰지 못한 까닭 (오류 문구에 들어감)
         */
        private void useSshAgent(JSch jsch, String keyProblem) throws Exception {
            var socket = sshAuthSock != null ? sshAuthSock : System.getenv("SSH_AUTH_SOCK");
            var cannot = "SFTP " + username + "@" + host + ":" + port + " cannot log in: " + keyProblem + ", no password, and ";
            var hint = " - add the key to ssh-agent (ssh-add) or set a valid private key path";
            if (socket == null || socket.isBlank()) {
                throw new SshAgentUnavailableException(cannot + "SSH_AUTH_SOCK is not set" + hint);
            }
            SSHAgentConnector connector;
            try {
                connector = new SSHAgentConnector(Path.of(socket));
            } catch (AgentProxyException e) {
                throw new SshAgentUnavailableException(cannot + "ssh-agent is not supported here (" + e.getMessage() + ")" + hint, e);
            }
            if (!connector.isAvailable()) {
                throw new SshAgentUnavailableException(cannot + "ssh-agent does not answer at " + socket + hint);
            }
            var agent = new AgentIdentityRepository(connector);
            if (agent.getIdentities().isEmpty()) {
                throw new SshAgentUnavailableException(cannot + "ssh-agent (" + socket + ") has no keys" + hint);
            }
            jsch.setIdentityRepository(agent);
        }

        /**
         * Verifies the server's host key against known_hosts unless explicitly disabled (fail-closed) | 명시적으로 끄지 않는 한 known_hosts 로 서버 호스트 키 검증
         */
        private void configureHostKeyChecking(JSch jsch, Session session) throws Exception {
            if (knownHostsPath != null && !knownHostsPath.isBlank()) {
                jsch.setKnownHosts(knownHostsPath);
                session.setConfig("StrictHostKeyChecking", "yes");
            } else if (allowUnknownHosts) {
                session.setConfig("StrictHostKeyChecking", "no");
            } else {
                var defaultKnownHosts = Paths.get(System.getProperty("user.home"), ".ssh", "known_hosts");
                if (Files.isReadable(defaultKnownHosts)) {
                    jsch.setKnownHosts(defaultKnownHosts.toString());
                } else {
                    if (S2Util.isKorean()) {
                        logger.warn("known_hosts 파일이 없어 SFTP 호스트 키를 검증할 수 없으므로 연결이 거부됩니다: {}. "
                                + "knownHostsPath 를 지정하거나, 신뢰할 수 있는 내부망이라면 allowUnknownHosts=true 로 설정하세요.",
                                defaultKnownHosts);
                    } else {
                        logger.warn("No known_hosts file to verify the SFTP host key, so connections will be refused: {}. "
                                + "Set knownHostsPath, or allowUnknownHosts=true on a trusted internal network.",
                                defaultKnownHosts);
                    }
                }
                session.setConfig("StrictHostKeyChecking", "yes");
            }
        }

        @Override
        public void passivateObject(PooledObject<Session> p) throws Exception {
            // 필요한 경우 세션 비활성화 로직 추가
        }
    }

    /**
     * 풀에서 세션을 빌린다. 실패하면 잠시 기다렸다가 최대 {@code MAX_RETRY_COUNT}번 시도한다.
     * @return 연결된 세션 (사용 후 {@link #returnSession(Session)}으로 반납)
     * @throws IllegalStateException {@link #close()} 이후에 호출했을 때
     * @throws InterruptedException  기다리는 중 인터럽트되었을 때 (인터럽트 상태는 유지됨)
     * @throws Exception             재시도해도 세션을 얻지 못했을 때
     */
    public Session getSession() throws Exception {
        return getSession(MAX_RETRY_COUNT);
    }

    /**
     * {@link #getSession()} 과 같고, 시도하는 횟수를 정한다. 실패한 뒤의 뒷정리처럼 오래 기다릴 수 없는 작업은 1을 준다.
     * @param maxAttempts 시도 횟수 (1 이상)
     * @return 연결된 세션 (사용 후 {@link #returnSession(Session)}으로 반납)
     * @throws Exception 세션을 얻지 못했을 때 ({@link #getSession()} 참고)
     */
    public Session getSession(int maxAttempts) throws Exception {
        int retryCount = 0;
        Exception lastException = null;

        while (retryCount < maxAttempts) {
            if (closed) {
                throw new IllegalStateException("SFTP session factory is closed");
            }
            var pool = sessionPool;
            var activityBefore = poolActivity(pool);
            try {
                // 풀이 가득 차면 blockWhenExhausted + sessionMaxWaitMillis 대기가 정상적인 backpressure 역할을 한다.
                var session = pool.borrowObject(Duration.ofMillis(sessionMaxWaitMillis));
                if (session != null) {
                    owners.put(session, new WeakReference<>(pool));
                    if (!session.isConnected()) {
                        try {
                            connectLimited(session);
                        } catch (Exception e) {
                            discardSession(session);
                            throw e;
                        }
                    }
                    return session;
                }
            } catch (InterruptedException e) {
                // 인터럽트는 재시도하지 않는다 (종료 중인 실행기 등이 알 수 있도록 상태를 되살려 전파)
                Thread.currentThread().interrupt();
                throw e;
            } catch (SshAgentUnavailableException e) {
                // 에이전트에 키가 없으면 다시 해도 같다 — 기다리지 않고 바로 알린다(스택 없이 한 줄)
                if (S2Util.isKorean()) {
                    logger.warn("SFTP 인증 수단이 없습니다 - {}", e.getMessage());
                } else {
                    logger.warn("No SFTP credentials - {}", e.getMessage());
                }
                throw e;
            } catch (Exception e) {
                lastException = e;
                if (closed) {
                    throw new IllegalStateException("SFTP session factory is closed", e);
                }
                if (retryCount + 1 < maxAttempts) {
                    if (S2Util.isKorean()) {
                        logger.warn("세션 획득 실패 (시도 {}/{}) - {} [{}]", retryCount + 1, maxAttempts, e.toString(),
                                getPoolStatus());
                    } else {
                        logger.warn("Cannot get a session (attempt {}/{}) - {} [{}]", retryCount + 1, maxAttempts, e.toString(),
                                getPoolStatus());
                    }
                } else {
                    if (S2Util.isKorean()) {
                        logger.error("세션 획득 실패 (시도 {}/{}) [{}]", retryCount + 1, maxAttempts, getPoolStatus(), e);
                    } else {
                        logger.error("Cannot get a session (attempt {}/{}) [{}]", retryCount + 1, maxAttempts, getPoolStatus(), e);
                    }
                }

                // 모든 세션이 사용 중이라 기다리다 시간이 다 된 것은 정상적인 과부하이므로 풀을 다시 만들지 않는다. 다시 만들면
                // 옛 풀의 세션이 살아 있는 채로 새 풀이 또 maxTotal 개까지 열어, 서버를 더 압박하고 연결 수가 상한을 넘는다.
                // 사용 중인 세션이 상한보다 적은데도 빌리지 못했을 때만 풀 고장으로 보고 재초기화한다 (디바운스 적용).
                // 기다리는 동안 다른 스레드가 빌리거나 반납했으면 풀은 움직이고 있는 것이다 (시간이 다 된 직후 반납되면 사용 중인 수만으로는 고장처럼 보임).
                // 맺고 있는 연결도 사용 중으로 센다 (서버가 느려 연결이 대기 시간보다 오래 걸려도 고장이 아님).
                if (e instanceof NoSuchElementException && pool == sessionPool
                        && pool.getNumActive() + connecting.get() < pool.getMaxTotal() && poolActivity(pool) == activityBefore) {
                    forceResetPool();
                }
            }
            retryCount++;

            if (retryCount < maxAttempts) {
                // 여러 스레드가 같은 순간에 다시 몰리지 않도록 대기 시간을 흩뜨린다 (0.5~1.5초)
                Thread.sleep(500L + ThreadLocalRandom.current().nextLong(1000L));
            }
        }

        throw new Exception(
                "Retries exhausted - last error: " + (lastException != null ? lastException.getMessage() : "unknown error"),
                lastException);
    }

    /**
     * 빌린 세션을 아직 쓰고 있다고 알린다. 오래 걸리는 전송이 방치된 세션으로 회수되지 않게, 전송이 이어지는 동안 가끔 부른다.
     * @param session 빌린 세션 (반납했거나 null 이면 무시)
     */
    public void markInUse(Session session) {
        var owner = session != null ? owners.get(session) : null;
        var pool = owner != null ? owner.get() : null;
        if (pool != null) {
            try {
                pool.use(session);
            } catch (RuntimeException ignored) {
                // 그사이 반납되거나 회수된 세션
            }
        }
    }

    /** 풀이 빌려주고 돌려받고 만든 횟수와 {@link #moves} 의 합 — 기다리는 동안 풀이 움직였는지 볼 때 쓴다 */
    private long poolActivity(GenericObjectPool<Session> pool) {
        return pool.getBorrowedCount() + pool.getReturnedCount() + pool.getCreatedCount() + moves.get();
    }

    /** 세션을 빌려준 풀을 찾고 기록을 지운다. 이미 돌려받았거나 풀이 사라졌으면 null */
    private GenericObjectPool<Session> takeOwner(Session session) {
        moves.incrementAndGet();
        var owner = owners.remove(session);
        return owner != null ? owner.get() : null;
    }

    /**
     * Closes a borrowed session instead of returning it to the pool. Use it when the server stopped answering on the
     * session: it can still look connected, and returning it would hand the same dead connection to the next caller.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 빌린 세션을 풀에 돌려주지 않고 닫는다. 서버가 이 세션에서 응답하지 않을 때 쓴다 — 그런 세션도 연결된 것으로 보일 수 있어, 반납하면
     * 다음 호출이 같은 죽은 연결을 다시 받는다.
     * @param session 버릴 세션 (null 이면 무시)
     */
    public void discardSession(Session session) {
        if (session != null) {
            try {
                var owner = takeOwner(session);
                if (owner != null) {
                    owner.invalidateObject(session);
                }
            } catch (Exception e) {
                if (S2Util.isKorean()) {
                    logger.warn("세션 무효화 실패: {}", e.getMessage());
                } else {
                    logger.warn("Cannot invalidate the session: {}", e.getMessage());
                }
            } finally {
                try {
                    session.disconnect();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 풀을 새로 만들어 바꾼다. 빌려준 세션은 반납될 때 닫힌다 (시험에서 부르도록 패키지에 연다) */
    synchronized void forceResetPool() {
        if (closed) {
            return;
        }
        // synchronized 로 직렬화되어 들어온 뒤에도, 직전 호출이 이미 최근에 풀을 새로 만들었다면
        // (다른 스레드가 동시에 같은 고갈 상태를 감지해 대기했던 경우) 중복 초기화를 건너뛴다.
        if (System.currentTimeMillis() - lastPoolResetAtMillis < MIN_RESET_INTERVAL_MILLIS) {
            if (S2Util.isKorean()) {
                logger.info("세션 풀이 최근에 이미 초기화되어 중복 초기화를 건너뜁니다.");
            } else {
                logger.info("The session pool was reset moments ago; skipping another reset.");
            }
            return;
        }

        try {
            if (S2Util.isKorean()) {
                logger.info("세션 풀 강제 초기화 시작 - 현재 상태: {}", getPoolStatus());
            } else {
                logger.info("Resetting the session pool - current state: {}", getPoolStatus());
            }

            // 1. 기존 풀 완전 종료
            try {
                sessionPool.close();
            } catch (Exception e) {
                if (S2Util.isKorean()) {
                    logger.warn("기존 세션 풀 종료 중 오류: {}", e.getMessage());
                } else {
                    logger.warn("Error while closing the old session pool: {}", e.getMessage());
                }
            }

            // 2. 새로운 세션 풀 생성
            // 2~3. 새로운 세션 풀 생성 및 공통 설정 적용 (생성자에서 지정된 커스텀 크기를 그대로 유지한다)
            var newPool = createSessionPool(sessionMaxTotal, sessionMinIdle);

            // 4. 기존 풀 참조 교체
            this.sessionPool = newPool;
            if (closed) {
                // 바꾸는 사이 close() 가 옛 풀만 닫았다: 새 풀이 정비 스레드·연결과 함께 남지 않게 닫는다
                newPool.close();
                return;
            }
            this.lastPoolResetAtMillis = System.currentTimeMillis();

            // 5. 최소 세션 생성 (빌렸다 바로 반납하면 같은 세션만 되돌아와 1개만 생기므로 preparePool 로 minIdle 개를 채운다)
            try {
                newPool.preparePool();
            } catch (Exception e) {
                if (S2Util.isKorean()) {
                    logger.error("초기 세션 생성 실패: {}", e.getMessage(), e);
                } else {
                    logger.error("Cannot create the initial sessions: {}", e.getMessage(), e);
                }
            }

            if (S2Util.isKorean()) {
                logger.info("세션 풀 강제 초기화 완료 - 현재 상태: {}", getPoolStatus());
            } else {
                logger.info("Session pool reset - current state: {}", getPoolStatus());
            }
        } catch (Exception e) {
            if (S2Util.isKorean()) {
                logger.error("세션 풀 강제 초기화 중 오류 발생: {}", e.getMessage(), e);
            } else {
                logger.error("Error while resetting the session pool: {}", e.getMessage(), e);
            }
        }
    }

    /**
     * 세션을 풀에 반납한다. 연결이 끊긴 세션은 버린다 (반납 시 검증(testOnReturn)이 연결 유지 메시지로 한 번 더 확인함).
     * @param session 반납할 세션 (null 이면 무시)
     */
    public void returnSession(Session session) {
        if (session == null) {
            return;
        }
        if (!session.isConnected()) {
            discardSession(session);
            return;
        }
        var owner = takeOwner(session);
        if (owner == null) {
            session.disconnect(); // 이미 돌려받았거나 빌려준 풀이 사라진 세션
            return;
        }
        try {
            owner.returnObject(session); // 닫힌 풀(재초기화·close 이후)이면 풀이 연결을 끊는다
        } catch (Exception e) {
            if (S2Util.isKorean()) {
                logger.debug("세션을 풀에 반납하지 못해 연결을 끊습니다: {}", e.getMessage());
            } else {
                logger.debug("Cannot return the session to the pool; disconnecting it: {}", e.getMessage());
            }
            try {
                session.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 세션 풀을 닫는다. 이후 {@link #getSession()}은 {@link IllegalStateException}을 던진다.
     */
    public void close() {
        closed = true;
        sessionPool.close(); // 세션 풀만 종료
    }

    public String getPoolStatus() {
        return String.format("Active: %d, Idle: %d, Max: %d", sessionPool.getNumActive(), sessionPool.getNumIdle(),
                sessionPool.getMaxTotal());
    }


    /**
     * Thrown when no private key or password is set and ssh-agent cannot supply a key | 개인키·비밀번호가 없고 ssh-agent 에서도 키를 얻지 못할 때
     * <p>
     * 다시 시도해도 결과가 같으므로 {@link #getSession()} 이 재시도하지 않는다.
     */
    public static final class SshAgentUnavailableException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        SshAgentUnavailableException(String message) {
            super(message);
        }

        SshAgentUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
