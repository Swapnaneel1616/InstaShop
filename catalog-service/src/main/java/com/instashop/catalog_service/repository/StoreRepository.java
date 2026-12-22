package com.instashop.catalog_service.repository;

import com.instashop.catalog_service.entity.Store;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface StoreRepository extends JpaRepository<Store, UUID> {

    Page<Store> findByActiveTrue(Pageable pageable);

    Optional<Store> findByIdAndActiveTrue(UUID id);

    boolean existsByIdAndActiveTrue(UUID id);
}