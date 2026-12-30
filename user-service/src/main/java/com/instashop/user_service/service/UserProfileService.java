package com.instashop.user_service.service;

import com.instashop.user_service.dto.UpdateProfileRequest;
import com.instashop.user_service.dto.UserProfileResponse;
import com.instashop.user_service.entity.UserProfile;
import com.instashop.user_service.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;


import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserProfileService {

    private final UserProfileRepository profileRepository;

    @Transactional
    public UserProfileResponse getOrCreate(UUID userId , String email){
        return toResponse(loadOrCreate(userId , email) , email);
    }

    @Transactional
    public UserProfileResponse update(UUID userId , String email , UpdateProfileRequest request){
        UserProfile profile = loadOrCreate(userId , email);
        profile.setName(request.getName().trim());
        profile.setPhone(request.getPhone() == null ? null : request.getPhone().trim());
        profileRepository.saveAndFlush(profile);
        return toResponse(profile , email);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockUser(UUID userId , String email){
        if(profileRepository.lockByUserId(userId).isEmpty()){
            profileRepository.insertIfMissing(userId , defaultName(email));
            profileRepository.lockByUserId(userId).orElseThrow();
        }
    }

    private UserProfile loadOrCreate(UUID userId , String email){
        return profileRepository.findById(userId).orElseGet(() -> {
            profileRepository.insertIfMissing(userId , defaultName(email));
            return profileRepository.findById(userId).orElseThrow();
        });
    }

    private String defaultName(String email){
        if (email == null || email.isBlank()){
            return "Customer";
        }
        int at = email.indexOf('@');
        String local = at > 0 ? email.substring(0, at) : email;
        return local.length() > 200 ? local.substring(0, 200) : local;
    }

    private UserProfileResponse toResponse(UserProfile profile, String email) {
        return UserProfileResponse.builder()
                .userId(profile.getUserId())
                .email(email)
                .name(profile.getName())
                .phone(profile.getPhone())
                .createdAt(profile.getCreatedAt())
                .updatedAt(profile.getUpdatedAt())
                .build();
    }
}
