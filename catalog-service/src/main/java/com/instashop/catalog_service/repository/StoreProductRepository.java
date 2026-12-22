package com.instashop.catalog_service.repository;

import com.instashop.catalog_service.dto.StoreProductResponse;
import com.instashop.catalog_service.entity.StoreProduct;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StoreProductRepository extends JpaRepository<StoreProduct, UUID> {
    List<StoreProduct> findByStoreIdAndAvailableTrue(UUID storeId);

    Optional<StoreProduct> findByStoreIdAndProductId(UUID storeId, UUID productId);

    @Query(
            value = """
            select new com.instashop.catalog_service.dto.StoreProductResponse(
                sp.id, p.id, p.name, p.category, p.unit, sp.price, sp.available)
            from StoreProduct sp
            join Product p on p.id = sp.productId
            where sp.storeId = :storeId
              and sp.available = true
              and (:category is null or lower(p.category) = :category)
              and (:minPrice is null or sp.price >= :minPrice)
              and (:maxPrice is null or sp.price <= :maxPrice)
              and (:namePattern is null or lower(p.name) like :namePattern escape '\\\\')
            """,
            countQuery = """
            select count(sp)
            from StoreProduct sp
            join Product p on p.id = sp.productId
            where sp.storeId = :storeId
              and sp.available = true
              and (:category is null or lower(p.category) = :category)
              and (:minPrice is null or sp.price >= :minPrice)
              and (:maxPrice is null or sp.price <= :maxPrice)
              and (:namePattern is null or lower(p.name) like :namePattern escape '\\\\')
            """
    )
    Page<StoreProductResponse> searchStoreProducts(
            @Param("storeId") UUID storeId,
            @Param("category") String category,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice,
            @Param("namePattern") String namePattern,
            Pageable pageable);
}