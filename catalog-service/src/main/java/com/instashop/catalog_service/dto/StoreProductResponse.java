package com.instashop.catalog_service.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoreProductResponse {
    private UUID storeProductId;
    private UUID productId;
    private String productName;
    private String category;
    private String unit;
    private BigDecimal price;
    private boolean available;
}
