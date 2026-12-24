package com.instashop.catalog_service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CachedStoreProduct {
    private UUID storeProductId;
    private UUID productId;
    private String productName;
    private String category;
    private String unit;
    private BigDecimal price;
    private boolean available;

    public static CachedStoreProduct from(StoreProductResponse r){
        return new CachedStoreProduct(r.getStoreProductId(), r.getProductId(), r.getProductName(), r.getCategory(), r.getUnit(), r.getPrice(), r.isAvailable());
    }

    public StoreProductResponse toResponse() {
        return new StoreProductResponse(storeProductId, productId, productName, category, unit, price, available);
    }
}
