package com.instashop.auth_service.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.instashop.auth_service.exception.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Service
public class LoginRateLimitService {

    private static final long REDIS_RETRY_MS = 30_000;
    private static final long LOCAL_MAX_ENTRIES = 100_000;

    private final StringRedisTemplate redis;
    private final long maxFailures;
    private final Duration window;
    private final Duration block;

    private final Cache<String, AtomicLong> localFailures;
    private final Cache<String, Boolean> localBlocks;
    private volatile long redisRetryAt = 0;

    public LoginRateLimitService(StringRedisTemplate redis,
                                 @Value("${app.security.login-max-failures}") long maxFailures,
                                 @Value("${app.security.login-window-seconds}") long windowSeconds,
                                 @Value("${app.security.login-block-seconds}") long blockSeconds) {
        this.redis = redis;
        this.maxFailures = maxFailures;
        this.window = Duration.ofSeconds(windowSeconds);
        this.block = Duration.ofSeconds(blockSeconds);
        this.localFailures = Caffeine.newBuilder()
                .expireAfterWrite(window)
                .maximumSize(LOCAL_MAX_ENTRIES)
                .build();
        this.localBlocks = Caffeine.newBuilder()
                .expireAfterWrite(block)
                .maximumSize(LOCAL_MAX_ENTRIES)
                .build();
    }

    public void checkAllowed(String ip, String email) {
        String key = blockKey(ip, email);
        boolean blocked = localBlocks.getIfPresent(key) != null;

        if (!blocked && redisAvailable()) {
            try {
                blocked = Boolean.TRUE.equals(redis.hasKey(key));
            } catch (DataAccessException e) {
                markRedisDown(e);
            }
        }

        if (blocked) {
            throw new ApiException("Too Many Login Attempts. Try again later.", HttpStatus.TOO_MANY_REQUESTS);
        }
    }

    public void onFailure(String ip, String email) {
        if (redisAvailable()) {
            try {
                String failKey = failKey(ip, email);
                Long n = redis.opsForValue().increment(failKey);
                if (n != null && n == 1L) {
                    redis.expire(failKey, window);
                }
                if (n != null && n >= maxFailures) {
                    redis.opsForValue().set(blockKey(ip, email), "1", block);
                    redis.delete(failKey);
                }
                return;
            } catch (DataAccessException e) {
                markRedisDown(e);
            }
        }
        localFailure(ip, email);
    }

    public void onSuccess(String ip, String email) {
        localFailures.invalidate(failKey(ip, email));
        localBlocks.invalidate(blockKey(ip, email));

        if (!redisAvailable()) {
            return;
        }
        try {
            redis.delete(failKey(ip, email));
            redis.delete(blockKey(ip, email));
        } catch (DataAccessException e) {
            markRedisDown(e);
        }
    }

    private void localFailure(String ip, String email) {
        String failKey = failKey(ip, email);
        long n = localFailures.get(failKey, k -> new AtomicLong()).incrementAndGet();
        if (n >= maxFailures) {
            localBlocks.put(blockKey(ip, email), Boolean.TRUE);
            localFailures.invalidate(failKey);
        }
    }

    private boolean redisAvailable() {
        return System.currentTimeMillis() >= redisRetryAt;
    }

    private void markRedisDown(DataAccessException e) {
        redisRetryAt = System.currentTimeMillis() + REDIS_RETRY_MS;
        log.warn("Redis unavailable, using in-memory login limits for {}s: {}",
                REDIS_RETRY_MS / 1000, e.getMessage());
    }

    private String failKey(String ip, String email) {
        return "auth:login:fail:" + ip + ":" + email.toLowerCase();
    }

    private String blockKey(String ip, String email) {
        return "auth:login:block:" + ip + ":" + email.toLowerCase();
    }
}