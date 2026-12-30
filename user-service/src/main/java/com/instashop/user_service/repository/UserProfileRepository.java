package com.instashop.user_service.repository;

import com.instashop.user_service.entity.UserProfile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {

    @Modifying
    @Query(value = """
            insert into user_profiles (user_id, name, created_at, updated_at)
            values (:userId, :name, now(), now())
            on conflict (user_id) do nothing
            """, nativeQuery = true)
    int insertIfMissing(@Param("userId") UUID userId, @Param("name") String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from UserProfile p where p.userId = :userId")
    Optional<UserProfile> lockByUserId(@Param("userId") UUID userId);

}