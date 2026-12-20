package com.instashop.catalog_service.controller;

import com.instashop.catalog_service.dto.PageResponse;
import com.instashop.catalog_service.dto.StoreProductResponse;
import com.instashop.catalog_service.dto.StoreResponse;
import com.instashop.catalog_service.service.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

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
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(catalogService.listProductsForStore(storeId, page, size));
    }
}