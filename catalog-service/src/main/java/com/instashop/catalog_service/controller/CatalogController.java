package com.instashop.catalog_service.controller;

import com.instashop.catalog_service.dto.*;
import com.instashop.catalog_service.service.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CatalogController {
    private final CatalogService catalogService;

    @GetMapping("/stores")
    public ResponseEntity<PageResponse<StoreResponse>> listStores(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(catalogService.listStores(page, size));
    }

    @GetMapping("/stores/{storeId}")
    public ResponseEntity<StoreResponse> getStore(@PathVariable UUID storeId) {
        return ResponseEntity.ok(catalogService.getStore(storeId));
    }

    @GetMapping("/stores/{storeId}/products")
    public ResponseEntity<PageResponse<StoreProductResponse>> listProducts(
            @PathVariable UUID storeId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "NAME_ASC") ProductSort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ProductFilter filter = new ProductFilter(category, minPrice, maxPrice, q);
        return ResponseEntity.ok(catalogService.listProductsForStore(storeId, filter, sort, page, size));
    }
}