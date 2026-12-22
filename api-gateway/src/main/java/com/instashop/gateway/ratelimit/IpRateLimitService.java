package com.instashop.gateway.ratelimit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class IpRateLimitService {

    private static final long REDIS_RETRY_MS = 30_000;

    private final StringRedisTemplate redis;

    @Value("${app.security.rl-ip-limit}")
    private long limit;

    @Value("${app.security.rl-ip-window-seconds}")
    private long windowSeconds;

    private volatile long redisRetryAt = 0;

    public boolean tryConsume(String ip) {
        if (System.currentTimeMillis() < redisRetryAt) {
            return true;
        }
        String key = "rl:ip:" + ip;
        try {
            Long n = redis.opsForValue().increment(key);
            if (n != null && n == 1L) {
                redis.expire(key, Duration.ofSeconds(windowSeconds));
            }
            return n == null || n <= limit;
        } catch (DataAccessException e) {
            redisRetryAt = System.currentTimeMillis() + REDIS_RETRY_MS;
            log.warn("Rate limiter unavailable, allowing requests for {}s: {}", REDIS_RETRY_MS / 1000, e.getMessage());
            return true;
        }
    }
}