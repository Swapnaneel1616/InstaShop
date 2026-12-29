package com.instashop.user_service.controller;

import com.instashop.user_service.dto.UpdateProfileRequest;
import com.instashop.user_service.dto.UserProfileResponse;
import com.instashop.user_service.exception.ApiException;
import com.instashop.user_service.service.UserProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserProfileService profileService;

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getMe(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(profileService.getOrCreate(userId(jwt), jwt.getClaimAsString("email")));
    }

    @PutMapping("/me")
    public ResponseEntity<UserProfileResponse> updateMe(@AuthenticationPrincipal Jwt jwt,
                                                        @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(profileService.update(userId(jwt), jwt.getClaimAsString("email"), request));
    }

    private UUID userId(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ApiException("Invalid token", HttpStatus.UNAUTHORIZED);
        }
    }
}