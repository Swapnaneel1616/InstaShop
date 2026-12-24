package com.instashop.catalog_service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CachedPage<T> {
    private List<T> items;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
    private boolean hasNext;


    public static <T> CachedPage<T> from(PageResponse<T> source) {
        return new CachedPage<>(source.getItems(), source.getPage(), source.getSize(),
                source.getTotalElements(), source.getTotalPages(), source.isHasNext());
    }

    public PageResponse<T> toPageResponse(){
        return new PageResponse<>(items, page, size, totalElements, totalPages, hasNext);
    }
}
