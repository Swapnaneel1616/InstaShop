package com.instashop.catalog_service.service;

import com.instashop.catalog_service.cache.CatalogCache;
import com.instashop.catalog_service.dto.CachedPage;
import com.instashop.catalog_service.dto.CachedStoreProduct;
import com.instashop.catalog_service.dto.PageResponse;
import com.instashop.catalog_service.dto.ProductFilter;
import com.instashop.catalog_service.dto.ProductSort;
import com.instashop.catalog_service.dto.StoreProductResponse;
import com.instashop.catalog_service.dto.StoreResponse;
import com.instashop.catalog_service.entity.Store;
import com.instashop.catalog_service.exception.ApiException;
import com.instashop.catalog_service.repository.StoreProductRepository;
import com.instashop.catalog_service.repository.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CatalogService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_RESULT_WINDOW = 10_000;
    private static final int MAX_TEXT_LENGTH = 100;
    private static final BigDecimal MAX_PRICE = new BigDecimal("10000000");

    private final StoreRepository storeRepository;
    private final StoreProductRepository storeProductRepository;
    private final CatalogCache cache;

    @Transactional(readOnly = true)
    public PageResponse<StoreResponse> listStores(int page, int size) {
        Pageable pageable = pageRequest(page, size, Sort.by("name", "id"));
        String key = cache.storesKey(pageable.getPageNumber(), pageable.getPageSize());

        Optional<CachedPage<StoreResponse>> cached = cache.getStores(key);
        if (cached.isPresent()) {
            return cached.get().toPageResponse();
        }

        Page<Store> stores = storeRepository.findByActiveTrue(pageable);
        List<StoreResponse> items = stores.getContent().stream()
                .map(this::toStoreResponse)
                .toList();

        PageResponse<StoreResponse> response = PageResponse.of(stores, items);
        cache.putStores(key, CachedPage.from(response));
        return response;
    }

    @Transactional(readOnly = true)
    public StoreResponse getStore(UUID storeId) {
        String key = cache.storeKey(storeId);
        Optional<StoreResponse> cached = cache.getStore(key);
        if (cached.isPresent()) {
            return cached.get();
        }

        Store store = storeRepository.findByIdAndActiveTrue(storeId)
                .orElseThrow(() -> new ApiException("Store not found", HttpStatus.NOT_FOUND));
        StoreResponse response = toStoreResponse(store);
        cache.putStore(key, response);
        return response;
    }

    @Transactional(readOnly = true)
    public PageResponse<StoreProductResponse> listProductsForStore(
            UUID storeId, ProductFilter filter, ProductSort sort, int page, int size) {

        validatePriceRange(filter);
        String category = normalize(filter.category(), "category");
        String q = normalize(filter.q(), "q");
        Pageable pageable = pageRequest(page, size, sort.toSort());

        if (!storeRepository.existsByIdAndActiveTrue(storeId)) {
            throw new ApiException("Store not found", HttpStatus.NOT_FOUND);
        }

        String key = cache.productsKey(storeId, category, filter.minPrice(), filter.maxPrice(), q,
                sort, pageable.getPageNumber(), pageable.getPageSize());
        Optional<CachedPage<CachedStoreProduct>> cached = cache.getProducts(key);
        if (cached.isPresent()) {
            CachedPage<CachedStoreProduct> cachedPage = cached.get();
            List<StoreProductResponse> items = cachedPage.getItems().stream()
                    .map(CachedStoreProduct::toResponse)
                    .toList();
            return new PageResponse<>(items, cachedPage.getPage(), cachedPage.getSize(),
                    cachedPage.getTotalElements(), cachedPage.getTotalPages(), cachedPage.isHasNext());
        }

        String namePattern = q == null ? null : "%" + escapeLike(q) + "%";
        Page<StoreProductResponse> result = storeProductRepository.searchStoreProducts(
                storeId, category, filter.minPrice(), filter.maxPrice(), namePattern, pageable);

        PageResponse<StoreProductResponse> response = PageResponse.of(result, result.getContent());

        List<CachedStoreProduct> cachedItems = response.getItems().stream()
                .map(CachedStoreProduct::from)
                .toList();
        CachedPage<CachedStoreProduct> toCache = new CachedPage<>(
                cachedItems,
                response.getPage(),
                response.getSize(),
                response.getTotalElements(),
                response.getTotalPages(),
                response.isHasNext());
        cache.putProducts(key, toCache);
        return response;
    }

    private Pageable pageRequest(int page, int size, Sort sort) {
        if (page < 0) {
            throw new ApiException("page must be 0 or greater", HttpStatus.BAD_REQUEST);
        }
        int safeSize = size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        if ((long) page * safeSize >= MAX_RESULT_WINDOW) {
            throw new ApiException(
                    "Only the first " + MAX_RESULT_WINDOW + " results can be paged; narrow your filters",
                    HttpStatus.BAD_REQUEST);
        }
        return PageRequest.of(page, safeSize, sort);
    }

    private void validatePriceRange(ProductFilter filter) {
        checkPrice(filter.minPrice(), "minPrice");
        checkPrice(filter.maxPrice(), "maxPrice");
        if (filter.minPrice() != null && filter.maxPrice() != null
                && filter.minPrice().compareTo(filter.maxPrice()) > 0) {
            throw new ApiException("minPrice cannot be greater than maxPrice", HttpStatus.BAD_REQUEST);
        }
    }

    private void checkPrice(BigDecimal value, String name) {
        if (value == null) {
            return;
        }
        if (value.signum() < 0 || value.compareTo(MAX_PRICE) > 0) {
            throw new ApiException(name + " must be between 0 and " + MAX_PRICE, HttpStatus.BAD_REQUEST);
        }
    }

    private String normalize(String value, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            throw new ApiException(name + " must be at most " + MAX_TEXT_LENGTH + " characters",
                    HttpStatus.BAD_REQUEST);
        }
        return trimmed.toLowerCase();
    }

    private String escapeLike(String value) {
        return value.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private StoreResponse toStoreResponse(Store store) {
        return StoreResponse.builder()
                .id(store.getId())
                .name(store.getName())
                .address(store.getAddress())
                .active(store.isActive())
                .build();
    }
}