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

    private final StringRedisTemplate redis;

    @Value("${app.security.rl-ip-limit}")
    private long limit;

    @Value("${app.security.rl-ip-window-seconds}")
    private long windowSeconds;

    public boolean tryConsume(String ip) {
        String key = "rl:ip:" + ip;
        try {
            Long n = redis.opsForValue().increment(key);
            if (n != null && n == 1L) {
                redis.expire(key, Duration.ofSeconds(windowSeconds));
            }
            return n == null || n <= limit;
        } catch (DataAccessException e) {
            log.warn("Rate limiter unavailable, allowing request: {}", e.getMessage());
            return true;
        }
    }
}