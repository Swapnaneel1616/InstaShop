package com.instashop.catalog_service.dto;

import org.springframework.data.domain.Sort;

public enum ProductSort {
    NAME_ASC(Sort.by(Sort.Direction.ASC, "p.name")),
    NAME_DESC(Sort.by(Sort.Direction.DESC, "p.name")),
    PRICE_ASC(Sort.by(Sort.Direction.ASC, "sp.price")),
    PRICE_DESC(Sort.by(Sort.Direction.DESC, "sp.price")),
    NEWEST(Sort.by(Sort.Direction.DESC, "p.createdAt"));

    private final Sort sort;

    ProductSort(Sort sort) {
        this.sort = sort.and(Sort.by(Sort.Direction.ASC, "sp.id"));
    }

    public Sort toSort() {
        return sort;
    }
}