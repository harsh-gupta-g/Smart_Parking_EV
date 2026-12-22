package com.smartparking.model;

import java.time.LocalDateTime;

public class Floor {

    private final long id;
    private final int floorNumber;
    private final String name;
    private final LocalDateTime createdAt;

    public Floor(long id, int floorNumber, String name, LocalDateTime createdAt) {
        this.id = id;
        this.floorNumber = floorNumber;
        this.name = name;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public int getFloorNumber() {
        return floorNumber;
    }

    public String getName() {
        return name;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
