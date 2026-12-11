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
package io.github.devers2.s2kit.support;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;

/**
 * In-memory request rate limiter keyed by any string (member id, client IP, e-mail address …), built on Bucket4j token buckets.
 * <ul>
 * <li>Each key gets its own bucket with every {@link Builder#limit limit} applied together (for example a short burst limit and a longer sustained one).
 * Tokens refill continuously, so a client that slows down is let through again without waiting for a window boundary.</li>
 * <li>Lock-free per request (one map lookup and one compare-and-set), so it can sit in front of every request.</li>
 * <li>Memory stays bounded: keys idle for the longest period are dropped (their bucket would be full again, so nothing is lost),
 * and when more than {@link Builder#maxKeys maxKeys} keys are live (a flood of distinct keys) the least recently used ones are dropped.</li>
 * <li>Counts are kept per JVM. With several servers behind a load balancer each server counts on its own, so the effective limit grows with the number of servers.
 * Use it for abuse protection, and keep limits that must be exact (sign-in failures across servers, e-mails sent) in a shared store.</li>
 * <li>Requires {@code com.bucket4j:bucket4j_jdk17-core} on the classpath (s2-kit declares it {@code compileOnly}).</li>
 * </ul>
 * <pre>{@code
 * S2RateLimiter pages = S2RateLimiter.builder()
 *         .limit(40, Duration.ofSeconds(10))   // burst
 *         .limit(120, Duration.ofMinutes(1))   // sustained
 *         .build();
 * S2RateLimiter.Result result = pages.tryAcquire(clientIp);
 * if (!result.allowed()) {
 *     response.setHeader("Retry-After", String.valueOf(result.retryAfterSeconds()));
 *     response.sendError(429);
 * }
 * }</pre>
 *
 * <p><b>[한국어 설명]</b></p>
 * 아무 문자열 키(회원 번호·클라이언트 IP·이메일 주소 등)별로 요청 횟수를 제한하는 메모리 방식 제한기. Bucket4j 토큰 버킷을 쓴다.
 * <ul>
 * <li>키마다 버킷 하나에 {@link Builder#limit limit} 로 더한 제한이 모두 걸린다(예: 짧은 순간 몰림 제한 + 긴 시간 평균 제한).
 * 토큰은 끊김 없이 차오르므로, 요청을 늦추면 시간 칸 경계를 기다리지 않고 다시 통과한다.</li>
 * <li>요청마다 잠금이 없다(맵 조회 한 번 + 비교 후 바꾸기 한 번) — 모든 요청 앞에 둘 수 있다.</li>
 * <li>메모리는 일정 이상 늘지 않는다: 가장 긴 기간 동안 쓰지 않은 키는 지운다(버킷이 다시 가득 찼을 것이라 잃는 정보가 없음).
 * 살아 있는 키가 {@link Builder#maxKeys maxKeys} 를 넘으면(서로 다른 키가 몰려옴) 가장 오래 안 쓴 키부터 지운다.</li>
 * <li>횟수는 JVM(서버)마다 따로 센다. 로드밸런서 뒤에 서버가 여러 대면 서버마다 세므로 실제 제한은 서버 수만큼 느슨해진다.
 * 남용을 거르는 데 쓰고, 서버를 가로질러 정확해야 하는 제한(로그인 실패·보낸 메일 수 등)은 공유 저장소(DB 등)에서 센다.</li>
 * <li>클래스 경로에 {@code com.bucket4j:bucket4j_jdk17-core} 가 있어야 한다(s2-kit 은 {@code compileOnly} 로 둔다).</li>
 * </ul>
 *
 * @author devers2
 * @since 2.2.1
 */
public final class S2RateLimiter {

    /** Default upper bound of live keys | 살아 있는 키 수 기본 상한 */
    public static final int DEFAULT_MAX_KEYS = 100_000;

    /**
     * Result of one attempt.
     *
     * <p><b>[한국어 설명]</b></p>
     * 한 번 시도한 결과.
     *
     * @param allowed whether the request may go on | 통과 여부
     * @param remaining tokens left after this attempt (0 when refused) | 이번 시도 뒤 남은 토큰(막혔으면 0)
     * @param retryAfter how long to wait until the request would be allowed ({@link Duration#ZERO} when allowed) | 다시 통과할 때까지 기다릴 시간(통과면 0)
     */
    public record Result(boolean allowed, long remaining, Duration retryAfter) {

        /**
         * Wait time in whole seconds, rounded up, for the {@code Retry-After} header (at least 1 when refused).
         *
         * <p><b>[한국어 설명]</b></p>
         * {@code Retry-After} 헤더용 대기 시간(초, 올림 — 막혔으면 1 이상).
         *
         * @return seconds to wait | 기다릴 초
         */
        public long retryAfterSeconds() {
            if (allowed) {
                return 0;
            }
            long seconds = (retryAfter.toMillis() + 999) / 1000;
            return Math.max(1, seconds);
        }
    }

    private record Limit(long capacity, Duration period) {
    }

    /** 키 하나의 버킷과 마지막으로 쓴 시각(나노초, timeMeter 기준) */
    private static final class Entry {
        final Bucket bucket;
        volatile long lastUsed;

        Entry(Bucket bucket, long lastUsed) {
            this.bucket = bucket;
            this.lastUsed = lastUsed;
        }
    }

    private final List<Limit> limits;
    private final int maxKeys;
    private final TimeMeter timeMeter;
    /** 이만큼 안 쓰면 버킷이 다시 가득 찬다 — 가장 긴 제한 기간 */
    private final long idleNanos;
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    /** 다음 정리 시각 — 한 스레드만 정리하도록 비교 후 바꾸기로 차지한다 */
    private final AtomicLong nextSweep;

    private S2RateLimiter(Builder builder) {
        this.limits = List.copyOf(builder.limits);
        this.maxKeys = builder.maxKeys;
        this.timeMeter = builder.timeMeter;
        this.idleNanos = limits.stream().mapToLong(limit -> limit.period().toNanos()).max().orElseThrow();
        this.nextSweep = new AtomicLong(timeMeter.currentTimeNanos() + idleNanos);
    }

    /**
     * Creates a builder.
     *
     * <p><b>[한국어 설명]</b></p>
     * 빌더를 만든다.
     *
     * @return a new builder | 새 빌더
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Tries to take one token for the key.
     *
     * <p><b>[한국어 설명]</b></p>
     * 키의 토큰 하나를 쓰려고 시도한다.
     *
     * @param key client key, for example a member id or an IP | 클라이언트 키(회원 번호·IP 등)
     * @return the result | 결과
     */
    public Result tryAcquire(String key) {
        return tryAcquire(key, 1);
    }

    /**
     * Tries to take {@code tokens} tokens for the key (heavier requests can cost more).
     *
     * <p><b>[한국어 설명]</b></p>
     * 키의 토큰을 {@code tokens} 개 쓰려고 시도한다(무거운 요청은 더 많이 쓰게 할 수 있음).
     *
     * @param key client key | 클라이언트 키
     * @param tokens tokens to take (1 or more) | 쓸 토큰 수(1 이상)
     * @return the result | 결과
     */
    public Result tryAcquire(String key, long tokens) {
        Objects.requireNonNull(key, "key");
        if (tokens < 1) {
            throw new IllegalArgumentException("tokens must be 1 or more: " + tokens);
        }
        long now = timeMeter.currentTimeNanos();
        Entry entry = entries.computeIfAbsent(key, k -> new Entry(newBucket(), now));
        entry.lastUsed = now;
        ConsumptionProbe probe = entry.bucket.tryConsumeAndReturnRemaining(tokens);
        sweepIfDue(now);
        if (probe.isConsumed()) {
            return new Result(true, probe.getRemainingTokens(), Duration.ZERO);
        }
        return new Result(false, 0, Duration.ofNanos(probe.getNanosToWaitForRefill()));
    }

    /**
     * Forgets the key, so its next request starts with a full bucket (for example after a successful sign-in).
     *
     * <p><b>[한국어 설명]</b></p>
     * 키를 잊는다 — 다음 요청은 가득 찬 버킷으로 시작한다(예: 로그인에 성공하면 실패 횟수를 지움).
     *
     * @param key client key | 클라이언트 키
     */
    public void reset(String key) {
        entries.remove(key);
    }

    /**
     * Number of keys currently tracked (for monitoring).
     *
     * <p><b>[한국어 설명]</b></p>
     * 지금 기억하는 키 수(상태 확인용).
     *
     * @return tracked keys | 기억하는 키 수
     */
    public int size() {
        return entries.size();
    }

    private Bucket newBucket() {
        var builder = Bucket.builder().withCustomTimePrecision(timeMeter);
        for (Limit limit : limits) {
            builder.addLimit(Bandwidth.builder().capacity(limit.capacity()).refillGreedy(limit.capacity(), limit.period()).build());
        }
        return builder.build();
    }

    /**
     * 가장 긴 기간마다 한 번(또는 키가 상한을 넘으면 바로) 정리한다. 정리는 그 순간 요청한 스레드 하나가 맡는다.
     * 정리하는 사이 지워진 키를 쓰던 요청은 지워진 버킷에서 토큰을 쓸 수 있다(그만큼 잠깐 느슨해질 뿐 틀린 차단은 없음).
     */
    private void sweepIfDue(long now) {
        long due = nextSweep.get();
        boolean overflow = entries.size() > maxKeys;
        if (now < due && !overflow) {
            return;
        }
        if (!nextSweep.compareAndSet(due, now + idleNanos)) {
            return; // 다른 스레드가 정리 중
        }
        // 가장 긴 기간 동안 안 쓴 키는 버킷이 다시 가득 찼다 — 지워도 결과가 같다
        entries.values().removeIf(entry -> now - entry.lastUsed >= idleNanos);
        if (entries.size() > maxKeys) {
            evictLeastRecentlyUsed();
        }
    }

    /** 키가 몰려 상한을 넘으면 가장 오래 안 쓴 키부터 상한의 90% 까지 지운다(드문 경우라 정렬 비용을 감수) */
    private void evictLeastRecentlyUsed() {
        long[] lastUsed = entries.values().stream().mapToLong(entry -> entry.lastUsed).toArray();
        int target = (int) (maxKeys * 0.9);
        int drop = lastUsed.length - target;
        if (drop <= 0) {
            return;
        }
        Arrays.sort(lastUsed);
        long threshold = lastUsed[drop - 1];
        entries.values().removeIf(entry -> entry.lastUsed <= threshold);
    }

    /**
     * Builder of {@link S2RateLimiter}.
     *
     * <p><b>[한국어 설명]</b></p>
     * {@link S2RateLimiter} 빌더.
     */
    public static final class Builder {

        private final List<Limit> limits = new ArrayList<>();
        private int maxKeys = DEFAULT_MAX_KEYS;
        private TimeMeter timeMeter = TimeMeter.SYSTEM_MILLISECONDS;

        private Builder() {
        }

        /**
         * Adds a limit: at most {@code capacity} requests per {@code period}, refilled continuously. Several limits apply together.
         *
         * <p><b>[한국어 설명]</b></p>
         * 제한을 더한다: {@code period} 동안 최대 {@code capacity} 번, 끊김 없이 차오름. 여러 개를 더하면 모두 함께 걸린다.
         *
         * @param capacity requests allowed per period (1 or more) | 기간마다 허용하는 요청 수(1 이상)
         * @param period length of the period | 기간
         * @return this builder | 이 빌더
         */
        public Builder limit(long capacity, Duration period) {
            Objects.requireNonNull(period, "period");
            if (capacity < 1 || period.isZero() || period.isNegative()) {
                throw new IllegalArgumentException("capacity must be 1 or more and period positive: " + capacity + " / " + period);
            }
            limits.add(new Limit(capacity, period));
            return this;
        }

        /**
         * Upper bound of live keys (default {@value #DEFAULT_MAX_KEYS}). Beyond it the least recently used keys are dropped.
         *
         * <p><b>[한국어 설명]</b></p>
         * 살아 있는 키 수 상한(기본 {@value #DEFAULT_MAX_KEYS}). 넘으면 가장 오래 안 쓴 키부터 지운다.
         *
         * @param maxKeys upper bound (1 or more) | 상한(1 이상)
         * @return this builder | 이 빌더
         */
        public Builder maxKeys(int maxKeys) {
            if (maxKeys < 1) {
                throw new IllegalArgumentException("maxKeys must be 1 or more: " + maxKeys);
            }
            this.maxKeys = maxKeys;
            return this;
        }

        /** 시험용 시계 */
        Builder timeMeter(TimeMeter timeMeter) {
            this.timeMeter = Objects.requireNonNull(timeMeter, "timeMeter");
            return this;
        }

        /**
         * Builds the limiter. At least one {@link #limit} is required.
         *
         * <p><b>[한국어 설명]</b></p>
         * 제한기를 만든다. {@link #limit} 가 하나 이상 있어야 한다.
         *
         * @return the limiter | 제한기
         */
        public S2RateLimiter build() {
            if (limits.isEmpty()) {
                throw new IllegalStateException("At least one limit is required");
            }
            return new S2RateLimiter(this);
        }
    }
}
