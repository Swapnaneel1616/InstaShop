package com.instashop.auth_service.service;


import com.instashop.auth_service.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class LoginRateLimitService {

    private final StringRedisTemplate redis;

    @Value("${app.security.login-max-failures}")
    private long maxFailures;

    @Value("${app.security.login-window-seconds}")
    private long windowSeconds;

    @Value("${app.security.login-block-seconds}")
    private long blockSeconds;


    public void checkAllowed(String ip , String email){
        if(Boolean.TRUE.equals(redis.hasKey(blockKey(ip, email)))){
            throw new ApiException("Too Many Login Attempts. Try again later.", HttpStatus.TOO_MANY_REQUESTS);
        }
    }
    public void onFailure(String ip , String email){
        String failkey = failKey(ip , email);
        Long n = redis.opsForValue().increment(failkey);
        if(n!= null && n == 1L){
            redis.expire(failkey, Duration.ofSeconds(windowSeconds));
        }
        if(n!= null && n>=maxFailures){
            redis.opsForValue().set(blockKey(ip , email), "1", Duration.ofSeconds(blockSeconds));
            redis.delete(failkey);
        }
    }

    public void onSuccess(String ip , String email){
        redis.delete(failKey(ip , email));
        redis.delete(blockKey(ip , email));
    }

    private String failKey(String ip , String email){
        return "auth:login:fail:" + ip+ ":" + email.toLowerCase();
    }

    private String blockKey(String ip , String email){
        return "auth:login:block:" + ip+ ":" + email.toLowerCase();
    }
}
