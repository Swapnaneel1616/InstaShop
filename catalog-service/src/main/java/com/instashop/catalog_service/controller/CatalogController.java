package com.instashop.catalog_service.controller;

import com.instashop.catalog_service.dto.StoreProductResponse;
import com.instashop.catalog_service.dto.StoreResponse;
import com.instashop.catalog_service.service.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CatalogController {
    private final CatalogService catalogService;

    @GetMapping("/stores")
    public ResponseEntity<List<StoreResponse>> listStores(){
        return ResponseEntity.ok(catalogService.listStores());
    }

    @GetMapping("/stores/{storesId}")
    public ResponseEntity<StoreResponse> getStore(@PathVariable UUID storeId){
        return ResponseEntity.ok(catalogService.getStore(storeId));
    }

    @GetMapping("/stores/{storeId}/products")
    public ResponseEntity<List<StoreProductResponse>> listProducts(@PathVariable UUID storeId){
        return ResponseEntity.ok(catalogService.listProductsForStore(storeId));
    }
}
