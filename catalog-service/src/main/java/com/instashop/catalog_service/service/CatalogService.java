package com.instashop.catalog_service.service;

import com.instashop.catalog_service.dto.StoreProductResponse;
import com.instashop.catalog_service.dto.StoreResponse;
import com.instashop.catalog_service.entity.Product;
import com.instashop.catalog_service.entity.Store;
import com.instashop.catalog_service.entity.StoreProduct;
import com.instashop.catalog_service.exception.ApiException;
import com.instashop.catalog_service.repository.ProductRepository;
import com.instashop.catalog_service.repository.StoreProductRepository;
import com.instashop.catalog_service.repository.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CatalogService {
    private final StoreRepository storeRepository;
    private final ProductRepository productRepository;
    private final StoreProductRepository storeProductRepository;

    @Transactional(readOnly = true)
    public List<StoreResponse> listStores(){
        return storeRepository.findByActiveTrue().stream()
                .map(this::toStoreResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public StoreResponse getStore(UUID storeId){
        Store store = storeRepository.findById(storeId)
                .orElseThrow(()->new ApiException("Store not found" , HttpStatus.NOT_FOUND));
        return toStoreResponse(store);
    }

//    This method is currently performing N+1 query checking exists by Id and then searching making the downtime more
//    @Transactional(readOnly = true)
//    public List<StoreProductResponse> listProductsForStore(UUID storeId) {
//        if (!storeRepository.existsById(storeId)) {
//            throw new ApiException("Store not found", HttpStatus.NOT_FOUND);
//        }
//        return storeProductRepository.findByStoreIdAndAvailableTrue(storeId).stream()
//                .map(this::toStoreProductResponse)
//                .toList();
//    }

    @Transactional(readOnly = true)
    public List<StoreProductResponse> listProductsForStore(UUID storeId) {
        if(!storeRepository.existsById(storeId)) {
            throw new ApiException("Store not found", HttpStatus.NOT_FOUND);
        }
//      Query -> All available items for stores
        List<StoreProduct> storeProducts = storeProductRepository.findByStoreIdAndAvailableTrue(storeId);

//        Collects distinct product ids

        Set<UUID> productIds = storeProducts.stream()
                .map(StoreProduct::getProductId)
                .collect(Collectors.toSet());

//        Query: load all those products at once
        Map<UUID , Product> productsById = productRepository.findAllById(productIds).stream()
                .collect(Collectors.toMap(Product::getId , Function.identity()));

//        Query(0): MAtch each item to its product in memory
        return storeProducts.stream()
                .map(sp -> toStoreProductResponse(sp , productsById.get(sp.getProductId())))
                .toList();
    }

    private StoreProductResponse toStoreProductResponse(StoreProduct sp, Product product) {
        if (product == null) {
            throw new ApiException("Product not found", HttpStatus.NOT_FOUND);
        }
        return StoreProductResponse.builder()
                .storeProductId(sp.getId())
                .productId(product.getId())
                .productName(product.getName())
                .category(product.getCategory())
                .unit(product.getUnit())
                .price(sp.getPrice())
                .available(sp.isAvailable())
                .build();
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
