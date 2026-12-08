package com.instashop.catalog_service.entity;


import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "stores")
@Getter
@Setter
public class Store {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false , length = 200)
    private String name;

    @Column(nullable = false)
    private boolean active = true;

    @Column(length = 300)
    private String address;

    @Column(nullable = false , updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate(){
        createdAt= Instant.now();
    }
}
