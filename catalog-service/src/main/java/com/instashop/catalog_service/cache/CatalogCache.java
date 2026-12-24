package com.instashop.catalog_service.cache;

import com.instashop.catalog_service.dto.CachedPage;
import com.instashop.catalog_service.dto.CachedStoreProduct;
import com.instashop.catalog_service.dto.ProductSort;
import com.instashop.catalog_service.dto.StoreResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
public class CatalogCache {

    private static final long REDIS_RETRY_MS = 30_000;

    private final StringRedisTemplate redis;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Duration ttl;
    private volatile long redisRetryAt = 0;

    public CatalogCache(StringRedisTemplate redis,
                        @Value("${app.cache.ttl-seconds}") long ttlSeconds) {
        this.redis = redis;
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    public Optional<CachedPage<StoreResponse>> getStores(String key) {
        String json = read(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(this.json.readValue(json, new TypeReference<CachedPage<StoreResponse>>() {}));
        } catch (JacksonException e) {
            return discardBadEntry(key, e);
        }
    }

    public void putStores(String key, CachedPage<StoreResponse> value) {
        write(key, value);
    }

    public Optional<StoreResponse> getStore(String key) {
        String json = read(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(this.json.readValue(json, StoreResponse.class));
        } catch (JacksonException e) {
            return discardBadEntry(key, e);
        }
    }

    public void putStore(String key, StoreResponse value) {
        write(key, value);
    }

    public Optional<CachedPage<CachedStoreProduct>> getProducts(String key) {
        String json = read(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(this.json.readValue(json, new TypeReference<CachedPage<CachedStoreProduct>>() {}));
        } catch (JacksonException e) {
            return discardBadEntry(key, e);
        }
    }

    public void putProducts(String key, CachedPage<CachedStoreProduct> value) {
        write(key, value);
    }

    public String storesKey(int page, int size) {
        return "catalog:stores:" + page + ":" + size;
    }

    public String storeKey(UUID storeId) {
        return "catalog:store:" + storeId;
    }

    public String productsKey(UUID storeId, String category, BigDecimal minPrice, BigDecimal maxPrice,
                              String q, ProductSort sort, int page, int size) {
        return "catalog:store:" + storeId + ":products:"
                + part(category) + ":" + price(minPrice) + ":" + price(maxPrice) + ":" + part(q)
                + ":" + sort.name() + ":" + page + ":" + size;
    }

    private String read(String key) {
        if (!redisAvailable()) {
            return null;
        }
        try {
            return redis.opsForValue().get(key);
        } catch (DataAccessException e) {
            markRedisDown(e);
            return null;
        }
    }

    private void write(String key, Object value) {
        if (!redisAvailable()) {
            return;
        }
        try {
            redis.opsForValue().set(key, json.writeValueAsString(value), ttl);
        } catch (DataAccessException e) {
            markRedisDown(e);
        } catch (JacksonException e) {
            log.warn("Could not serialise cache entry {}: {}", key, e.getMessage());
        }
    }

    private <T> Optional<T> discardBadEntry(String key, JacksonException e) {
        log.warn("Discarding unreadable cache entry {}: {}", key, e.getMessage());
        try {
            redis.delete(key);
        } catch (DataAccessException ignored) {
            // Redis problem; the entry expires on its own via TTL
        }
        return Optional.empty();
    }

    private String part(String value) {
        if (value == null) {
            return "-";
        }
        return value.replace("%", "%25").replace(":", "%3A");
    }

    private String price(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }

    private boolean redisAvailable() {
        return System.currentTimeMillis() >= redisRetryAt;
    }

    private void markRedisDown(DataAccessException e) {
        redisRetryAt = System.currentTimeMillis() + REDIS_RETRY_MS;
        log.warn("Catalog cache unavailable, reading Postgres directly for {}s: {}",
                REDIS_RETRY_MS / 1000, e.getMessage());
    }
}