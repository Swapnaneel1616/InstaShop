package com.instashop.catalog_service.dto;

import lombok.*;

import java.util.UUID;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class StoreResponse {
    private UUID id;
    private String name;
    private String address;
    private boolean active;
}
