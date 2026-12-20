package com.instashop.gateway.ratelimit;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
//Implementing Fixed Window Rate Limiting
//Why not Leaky Bucket -> Since queuing will be expensive since WebMVC Tomcat runs on a single thread per request
//A strict leaky bucket delays or drops some of these even though the user is well under their per min budget
@Service
@RequiredArgsConstructor
public class IpRateLimitService {

    private final StringRedisTemplate redis;

    @Value("${app.security.rl-ip-limit}")
    private long limit;

    @Value("${app.security.rl-ip-window-seconds}")
    private long windowSeconds;

    public boolean tryConsume(String ip){
        String key = "rl:ip:" + ip;

        Long n = redis.opsForValue().increment(key);

        if(n!= null && n <= 1L){
            redis.expire(key , Duration.ofSeconds(windowSeconds));
        }

        return n == null || n <= limit;
    }

}
