package com.instashop.catalog_service.repository;

import com.instashop.catalog_service.entity.StoreProduct;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StoreProductRepository extends JpaRepository<StoreProduct, UUID> {
    List<StoreProduct> findByStoreIdAndAvailableTrue(UUID storeId);

    Page<StoreProduct> findByStoreIdAndAvailableTrue(UUID storeId, Pageable pageable);

    Optional<StoreProduct> findByStoreIdAndProductId(UUID storeId, UUID productId);
}