package com.instashop.user_service.repository;

import com.instashop.user_service.entity.UserProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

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
}