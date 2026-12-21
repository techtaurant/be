package com.techtaurant.mainserver.common.lock;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.techtaurant.mainserver.common.exception.ApiException;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Caffeine 캐시 기반 메모리 락 구현체
 * 단일 인스턴스 환경에서 동시성 제어를 위해 사용합니다.
 * 트랜잭션은 락 범위 내에서 관리되어 락 만료 전 커밋/롤백이 보장됩니다.
 */
@Component
@Primary
@RequiredArgsConstructor
public class CaffeineLock implements DistributedLock {
    private static final long DEFAULT_TTL_MILLIS = 30000L;
    private static final int TRANSACTION_TIMEOUT_BUFFER_SECONDS = 3;
    private static final int MAX_RETRY_COUNT = 3;
    private static final long BASE_DELAY_MILLIS = 50L;
    private static final long MAX_JITTER_MILLIS = 100L;

    private final TransactionTemplate transactionTemplate;

    private final Cache<String, Boolean> lockCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMillis(DEFAULT_TTL_MILLIS))
            .maximumSize(10000)
            .build();

    /**
     * 락을 획득하고 트랜잭션 내에서 작업을 수행한 후 자동 해제합니다.
     * 락 획득 실패 시 jitter를 적용한 재시도를 최대 3회 수행합니다.
     * 트랜잭션은 락 내부에서 시작되어 락 해제 전에 커밋/롤백됩니다.
     *
     * @param key 락 키
     * @param ttlMillis 락 TTL (트랜잭션 타임아웃은 이보다 짧게 설정됨)
     * @param action 락 획득 후 트랜잭션 내에서 수행할 작업
     * @return 작업 결과
     * @throws ApiException 락 획득 또는 해제 실패 시
     */
    @Override
    public <T> T withLockAndTransaction(String key, long ttlMillis, Supplier<T> action) {
        acquireLockWithRetry(key);
        try {
            int txTimeoutSeconds = calculateTransactionTimeout(ttlMillis);
            transactionTemplate.setTimeout(txTimeoutSeconds);
            T result = transactionTemplate.execute(status -> action.get());
            if (result == null) {
                throw new ApiException(LockStatus.TRANSACTION_FAILED, "Transaction returned null for key: " + key);
            }
            return result;
        } finally {
            releaseLock(key);
        }
    }

    /**
     * jitter를 적용한 재시도로 락을 획득합니다.
     * 최대 MAX_RETRY_COUNT회 시도하며, 각 시도 사이에 랜덤한 대기 시간을 둡니다.
     *
     * @param key 락 키
     * @throws ApiException 모든 재시도 실패 시
     */
    @SneakyThrows(InterruptedException.class)
    private void acquireLockWithRetry(String key) {
        for (int attempt = 0; attempt < MAX_RETRY_COUNT; attempt++) {
            boolean acquired = lockCache.asMap().putIfAbsent(key, true) == null;
            if (acquired) {
                return;
            }

            if (attempt < MAX_RETRY_COUNT - 1) {
                long delayMillis =
                        BASE_DELAY_MILLIS + ThreadLocalRandom.current().nextLong(MAX_JITTER_MILLIS);
                Thread.sleep(delayMillis);
            }
        }
        throw new ApiException(
                LockStatus.LOCK_ACQUISITION_FAILED,
                "Lock acquisition failed after " + MAX_RETRY_COUNT + " retries for key: " + key);
    }

    /**
     * 락 TTL을 기반으로 트랜잭션 타임아웃을 계산합니다.
     * 트랜잭션이 락 만료 전에 완료되도록 버퍼를 둡니다.
     */
    private int calculateTransactionTimeout(long ttlMillis) {
        int ttlSeconds = (int) (ttlMillis / 1000);
        return Math.max(1, ttlSeconds - TRANSACTION_TIMEOUT_BUFFER_SECONDS);
    }

    /**
     * 락을 해제합니다.
     * 락이 이미 만료되었거나 존재하지 않는 경우 트랜잭션 롤백을 위해 예외를 발생시킵니다.
     *
     * @param key 해제할 락 키
     * @throws ApiException 락 해제 실패 시 (만료로 인한 자동 해제 포함)
     */
    private void releaseLock(String key) {
        if (lockCache.asMap().remove(key) == null) {
            throw new ApiException(LockStatus.LOCK_RELEASE_FAILED, "Lock already expired or not found for key: " + key);
        }
    }
}
