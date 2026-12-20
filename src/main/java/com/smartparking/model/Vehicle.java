package com.smartparking.model;

import com.smartparking.model.enums.VehicleType;

import java.util.Objects;

public abstract class Vehicle {

    private final long id;
    private final String licensePlate;
    private final VehicleType type;

    protected Vehicle(long id, String licensePlate, VehicleType type) {
        this.id = id;
        this.licensePlate = normalizePlate(licensePlate);
        this.type = Objects.requireNonNull(type, "Vehicle type must not be null");
    }

    public static String normalizePlate(String rawPlate) {
        if (rawPlate == null || rawPlate.isBlank()) {
            throw new IllegalArgumentException("License plate must not be blank");
        }
        return rawPlate.trim().toUpperCase().replaceAll("\\s+", "");
    }

    public long getId() {
        return id;
    }

    public String getLicensePlate() {
        return licensePlate;
    }

    public VehicleType getType() {
        return type;
    }

    public boolean requiresCharging() {
        return false;
    }
}
