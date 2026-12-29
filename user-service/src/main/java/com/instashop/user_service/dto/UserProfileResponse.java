package com.instashop.user_service.dto;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Builder
public class UserProfileResponse {

    private UUID userId;
    private String email;
    private String name;
    private String phone;
    private Instant createdAt;
    private Instant updatedAt;

}
