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

        Store wholeFoods = new Store();
        wholeFoods.setName("Whole Foods — Downtown");
        wholeFoods.setAddress("100 Market St");
        wholeFoods.setActive(true);
        storeRepository.save(wholeFoods);

        Store costco = new Store();
        costco.setName("Costco — Suburb");
        costco.setAddress("500 Warehouse Ave");
        costco.setActive(true);
        storeRepository.save(costco);

        Product banana = product("Organic Banana", "Produce", "lb");
        Product milk = product("2% Milk", "Dairy", "gallon");
        Product bread = product("Sourdough Loaf", "Bakery", "each");

        link(wholeFoods, banana, "0.79");
        link(wholeFoods, milk, "4.49");
        link(wholeFoods, bread, "5.99");
        link(costco, banana, "0.59");
        link(costco, milk, "3.99");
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