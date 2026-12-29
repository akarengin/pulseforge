package com.akarengin.pulseforge.ingestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private IdempotencyService idempotencyService;

    @Test
    void checkAndSet_usesShortPendingTtl() {
        UUID workspaceId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        String key = "idempotency:" + workspaceId + ":event-1";
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(key, "pending", Duration.ofSeconds(30))).thenReturn(true);

        assertThat(idempotencyService.checkAndSet(workspaceId, "event-1")).isTrue();
        verify(valueOperations).setIfAbsent(key, "pending", Duration.ofSeconds(30));
    }

    @Test
    void checkAndSet_returnsFalseWhenKeyAlreadyExists() {
        UUID workspaceId = UUID.randomUUID();
        String key = "idempotency:" + workspaceId + ":event-1";
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(key, "pending", Duration.ofSeconds(30))).thenReturn(false);

        assertThat(idempotencyService.checkAndSet(workspaceId, "event-1")).isFalse();
    }

    @Test
    void markConfirmed_retriesAfterRedisFailure() {
        UUID workspaceId = UUID.randomUUID();
        String key = "idempotency:" + workspaceId + ":event-1";
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        // This simulates Redis failing once, then recovering on retry.
        when(valueOperations.setIfPresent(key, "confirmed", Duration.ofHours(1)))
                .thenThrow(new RuntimeException("Redis unavailable"))
                .thenReturn(true);

        idempotencyService.markConfirmed(workspaceId, "event-1");

        verify(valueOperations, times(2)).setIfPresent(key, "confirmed", Duration.ofHours(1));
    }

    @Test
    void markConfirmed_stopsAfterRetryWhenRedisRemainsUnavailable() {
        UUID workspaceId = UUID.randomUUID();
        String key = "idempotency:" + workspaceId + ":event-1";
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfPresent(key, "confirmed", Duration.ofHours(1)))
                .thenThrow(new RuntimeException("Redis unavailable"));

        idempotencyService.markConfirmed(workspaceId, "event-1");

        verify(valueOperations, times(2)).setIfPresent(key, "confirmed", Duration.ofHours(1));
    }
}
