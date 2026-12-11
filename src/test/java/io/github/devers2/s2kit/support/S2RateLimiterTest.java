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

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import io.github.bucket4j.TimeMeter;

class S2RateLimiterTest {

    /** 손으로 돌리는 시계 */
    private static final class FakeTime implements TimeMeter {
        final AtomicLong nanos = new AtomicLong(1_000_000_000L);

        @Override
        public long currentTimeNanos() {
            return nanos.get();
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }

        void advance(Duration duration) {
            nanos.addAndGet(duration.toNanos());
        }
    }

    @Test
    void 정한_수까지만_통과하고_기다릴_시간을_알려_준다() {
        FakeTime time = new FakeTime();
        S2RateLimiter limiter = S2RateLimiter.builder().limit(3, Duration.ofSeconds(3)).timeMeter(time).build();
        assertTrue(limiter.tryAcquire("a").allowed());
        assertTrue(limiter.tryAcquire("a").allowed());
        S2RateLimiter.Result last = limiter.tryAcquire("a");
        assertTrue(last.allowed());
        assertEquals(0, last.remaining());
        S2RateLimiter.Result refused = limiter.tryAcquire("a");
        assertFalse(refused.allowed());
        assertEquals(Duration.ofSeconds(1), refused.retryAfter()); // 3초에 3개 → 1초에 1개씩 찬다
        assertEquals(1, refused.retryAfterSeconds());
        // 다른 키는 따로 센다
        assertTrue(limiter.tryAcquire("b").allowed());
        // 1초 뒤 하나가 다시 찬다
        time.advance(Duration.ofSeconds(1));
        assertTrue(limiter.tryAcquire("a").allowed());
        assertFalse(limiter.tryAcquire("a").allowed());
    }

    @Test
    void 제한을_여러_개_주면_모두_걸린다() {
        FakeTime time = new FakeTime();
        // 순간 몰림 2개/1초 + 평균 4개/1분
        S2RateLimiter limiter = S2RateLimiter.builder().limit(2, Duration.ofSeconds(1)).limit(4, Duration.ofMinutes(1)).timeMeter(time).build();
        int allowed = 0;
        for (int second = 0; second < 10; second++) {
            for (int i = 0; i < 5; i++) {
                if (limiter.tryAcquire("k").allowed()) {
                    allowed++;
                }
            }
            time.advance(Duration.ofSeconds(1));
        }
        // 1분 제한(4개 + 10초 동안 0.67개 차오름) 때문에 10초 동안 4개만
        assertEquals(4, allowed);
    }

    @Test
    void 잊으면_가득_찬_버킷으로_다시_시작한다() {
        S2RateLimiter limiter = S2RateLimiter.builder().limit(1, Duration.ofMinutes(10)).timeMeter(new FakeTime()).build();
        assertTrue(limiter.tryAcquire("a").allowed());
        assertFalse(limiter.tryAcquire("a").allowed());
        limiter.reset("a");
        assertTrue(limiter.tryAcquire("a").allowed());
    }

    @Test
    void 오래_안_쓴_키는_지우고_키가_몰려도_상한을_지킨다() {
        FakeTime time = new FakeTime();
        S2RateLimiter limiter = S2RateLimiter.builder().limit(5, Duration.ofSeconds(10)).maxKeys(1000).timeMeter(time).build();
        for (int i = 0; i < 500; i++) {
            limiter.tryAcquire("old-" + i);
        }
        assertEquals(500, limiter.size());
        // 가장 긴 기간이 지나면 다음 요청 때 정리 — 지난 키는 버킷이 가득 찼으므로 지워도 결과가 같다
        time.advance(Duration.ofSeconds(11));
        limiter.tryAcquire("new");
        assertEquals(1, limiter.size());
        // 서로 다른 키 10만 개가 몰려와도 상한 근처를 넘지 않는다
        for (int i = 0; i < 100_000; i++) {
            limiter.tryAcquire("flood-" + i);
            assertTrue(limiter.size() <= 1001);
        }
    }

    @Test
    void 여러_스레드가_동시에_써도_정한_수만_통과한다() throws Exception {
        S2RateLimiter limiter = S2RateLimiter.builder().limit(100, Duration.ofHours(1)).build();
        AtomicInteger allowed = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        for (int t = 0; t < 8; t++) {
            pool.submit(() -> {
                start.await();
                for (int i = 0; i < 1000; i++) {
                    if (limiter.tryAcquire("same").allowed()) {
                        allowed.incrementAndGet();
                    }
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
        assertEquals(100, allowed.get());
    }

    @Test
    void 잘못된_설정은_만들_때_막는다() {
        assertThrows(IllegalStateException.class, () -> S2RateLimiter.builder().build());
        assertThrows(IllegalArgumentException.class, () -> S2RateLimiter.builder().limit(0, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> S2RateLimiter.builder().limit(1, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> S2RateLimiter.builder().maxKeys(0));
        S2RateLimiter limiter = S2RateLimiter.builder().limit(1, Duration.ofSeconds(1)).build();
        assertThrows(IllegalArgumentException.class, () -> limiter.tryAcquire("a", 0));
    }
}
