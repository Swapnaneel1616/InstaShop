package com.instashop.catalog_service.dto;

import java.math.BigDecimal;

public record ProductFilter(String category, BigDecimal minPrice, BigDecimal maxPrice, String q) {
}