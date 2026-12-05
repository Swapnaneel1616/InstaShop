package com.instashop.auth_service.service;

import com.instashop.auth_service.entity.RefreshSession;
import com.instashop.auth_service.entity.User;
import com.instashop.auth_service.exception.ApiException;
import com.instashop.auth_service.repository.RefreshSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshSessionRepository refreshSessionRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.refresh.days}")
    private long refreshDays;

    public String create(User user) {
        String raw = generateRawToken();
        RefreshSession session = new RefreshSession();
        session.setUserId(user.getId());
        session.setTokenHash(passwordEncoder.encode(raw));
        session.setExpiresAt(Instant.now().plusSeconds(refreshDays * 24 * 3600));
        session.setRevoked(false);
        refreshSessionRepository.save(session);
        // Return raw to client; only hash is stored. Prefix with session id so lookup is O(1).
        return session.getId() + "." + raw;
    }

    @Transactional
    public UUID validateAndGetUserId(String refreshToken) {
        RefreshSession session = findActiveSession(refreshToken);
        return session.getUserId();
    }

    /** Rotate: revoke old, issue new (recommended). */
    @Transactional
    public String rotate(String refreshToken) {
        RefreshSession old = findActiveSession(refreshToken);
        old.setRevoked(true);
        refreshSessionRepository.save(old);

        User stub = new User();
        stub.setId(old.getUserId());
        return create(stub);
    }

    @Transactional
    public void revoke(String refreshToken) {
        try {
            RefreshSession session = findActiveSession(refreshToken);
            session.setRevoked(true);
            refreshSessionRepository.save(session);
        } catch (ApiException ignored) {
            // already invalid — ok for logout
        }
    }

    @Transactional
    public void revokeAllForUser(UUID userId) {
        refreshSessionRepository.findByUserIdAndRevokedFalse(userId)
                .forEach(s -> {
                    s.setRevoked(true);
                    refreshSessionRepository.save(s);
                });
    }

    private RefreshSession findActiveSession(String refreshToken) {
        String[] parts = refreshToken.split("\\.", 2);
        if (parts.length != 2) {
            throw new ApiException("Invalid refresh token", HttpStatus.UNAUTHORIZED);
        }
        UUID sessionId;
        try {
            sessionId = UUID.fromString(parts[0]);
        } catch (IllegalArgumentException e) {
            throw new ApiException("Invalid refresh token", HttpStatus.UNAUTHORIZED);
        }
        String raw = parts[1];

        RefreshSession session = refreshSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ApiException("Invalid refresh token", HttpStatus.UNAUTHORIZED));

        if (session.isRevoked() || session.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException("Refresh token expired or revoked", HttpStatus.UNAUTHORIZED);
        }
        if (!passwordEncoder.matches(raw, session.getTokenHash())) {
            throw new ApiException("Invalid refresh token", HttpStatus.UNAUTHORIZED);
        }
        return session;
    }

    private String generateRawToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}