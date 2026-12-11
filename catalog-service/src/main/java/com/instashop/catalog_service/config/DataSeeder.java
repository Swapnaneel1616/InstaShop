package com.instashop.catalog_service.config;

import com.instashop.catalog_service.entity.Product;
import com.instashop.catalog_service.entity.Store;
import com.instashop.catalog_service.entity.StoreProduct;
import com.instashop.catalog_service.repository.ProductRepository;
import com.instashop.catalog_service.repository.StoreProductRepository;
import com.instashop.catalog_service.repository.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final StoreRepository storeRepository;
    private final ProductRepository productRepository;
    private final StoreProductRepository storeProductRepository;

    @Override
    public void run(String... args) {
        if (storeRepository.count() > 0) {
            return;
        }

        Store mart = new Store();
        mart.setName("InstaMart Local");
        mart.setAddress("12 Harbor Ave");
        mart.setActive(true);
        storeRepository.save(mart);

        Store style = new Store();
        style.setName("Urban Style");
        style.setAddress("88 Fashion Blvd");
        style.setActive(true);
        storeRepository.save(style);

        Product tee = product("Classic Tee", "Apparel", "each");
        Product jeans = product("Slim Jeans", "Apparel", "each");
        Product milk = product("Farm Milk", "Grocery", "gallon");
        Product bread = product("City Bakery Loaf", "Grocery", "each");

        link(style, tee, "24.99");
        link(style, jeans, "59.99");
        link(mart, milk, "3.49");
        link(mart, bread, "4.29");
    }

    private Product product(String name, String category, String unit) {
        Product p = new Product();
        p.setName(name);
        p.setCategory(category);
        p.setUnit(unit);
        return productRepository.save(p);
    }

    private void link(Store store, Product product, String price) {
        StoreProduct sp = new StoreProduct();
        sp.setStoreId(store.getId());
        sp.setProductId(product.getId());
        sp.setPrice(new BigDecimal(price));
        sp.setAvailable(true);
        storeProductRepository.save(sp);
    }
}