package com.instashop.auth_service.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "users",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_users_email", columnNames = "email"),
                @UniqueConstraint(name = "uk_users_google_sub", columnNames = "google_sub")
        }
)
@Getter
@Setter
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false , length = 320)
    private String email;

    //Will be null when user is signing up with google
    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "google_sub" , length = 255)
    private String googleSub;

    @Column(length = 200)
    private String name;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false , length = 20)
    private Role role = Role.CUSTOMER;

    @PrePersist
    void onCreate(){
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        if(role == null){
            role = Role.CUSTOMER;
        }
    }

    @PreUpdate
    void onUpdate(){
        updatedAt = Instant.now();
    }

}
