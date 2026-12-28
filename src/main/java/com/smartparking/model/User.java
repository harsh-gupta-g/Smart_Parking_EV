package com.smartparking.model;

import com.smartparking.model.enums.UserRole;

import java.time.LocalDateTime;

public class User {

    private final long id;
    private final String username;
    private final String passwordHash;
    private final String fullName;
    private final UserRole role;
    private final boolean active;
    private final LocalDateTime createdAt;

    public User(
            long id,
            String username,
            String passwordHash,
            String fullName,
            UserRole role,
            boolean active,
            LocalDateTime createdAt
    ) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
        this.active = active;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public UserRole getRole() {
        return role;
    }

    public boolean isActive() {
        return active;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
