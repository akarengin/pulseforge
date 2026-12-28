package com.akarengin.pulseforge.ingestion.service;

import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class IdempotencyService {

    private final RedisTemplate<String, String> redisTemplate;
    private static final long TTL_SECONDS = 3600;
    private static final Duration PENDING_TTL = Duration.ofSeconds(30);
    private static final String PREFIX = "idempotency";

    private static final String PENDING = "pending";
    private static final String CONFIRMED = "confirmed";

    public boolean checkAndSet(UUID workspaceId, String idempotencyKey) {
        String key = buildKey(workspaceId, idempotencyKey);
        return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(key, PENDING, PENDING_TTL));
    }

    public boolean isConfirmed(UUID workspaceId, String idempotencyKey) {
        return CONFIRMED.equals(redisTemplate.opsForValue().get(buildKey(workspaceId, idempotencyKey)));
    }

    public void markConfirmed(UUID workspaceId, String idempotencyKey) {
        String key = buildKey(workspaceId, idempotencyKey);
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                Boolean updated = redisTemplate.opsForValue().setIfPresent(key, CONFIRMED,
                        Duration.ofSeconds(TTL_SECONDS));
                if (!Boolean.TRUE.equals(updated)) {
                    log.warn("Reservation no longer present when marking confirmed: {}", key);
                }
                return;
            } catch (RuntimeException e) {
                if (attempt == 1) {
                    // The short pending TTL allows recovery if Redis remains unavailable.
                    log.warn("Failed to mark reservation confirmed after retry: {}", key, e);
                }
            }
        }
    }

    public void delete(UUID workspaceId, String idempotencyKey) {
        String key = buildKey(workspaceId, idempotencyKey);
        try {
            redisTemplate.delete(key);
        } catch (RuntimeException e) {
            log.warn("Failed to delete idempotency key: key={}, error={}", key, e.getMessage(), e);
            // fail-open: key may linger, but that's better than crashing during compensation
        }
    }

    private String buildKey(UUID workspaceId, String idempotencyKey) {
        return PREFIX + ":" + workspaceId + ":" + idempotencyKey;
    }
}
