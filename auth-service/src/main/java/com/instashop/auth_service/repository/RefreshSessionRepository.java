package com.instashop.auth_service.repository;

import com.instashop.auth_service.entity.RefreshSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RefreshSessionRepository extends JpaRepository<RefreshSession , UUID> {

    Optional<RefreshSession> findByTokenHashAndRevokedFalse(String tokenHash);
    List<RefreshSession> findByUserIdAndRevokedFalse(UUID userId);
}
