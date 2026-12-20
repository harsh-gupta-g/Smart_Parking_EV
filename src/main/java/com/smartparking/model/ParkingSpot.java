package com.smartparking.model;

import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;

import java.math.BigDecimal;
import java.util.Objects;

public abstract class ParkingSpot {

    private final long id;
    private final long floorId;
    private final int floorNumber;
    private final String spotCode;
    private final SpotType spotType;
    private SpotStatus status;

    protected ParkingSpot(
            long id,
            long floorId,
            int floorNumber,
            String spotCode,
            SpotType spotType,
            SpotStatus status
    ) {
        this.id = id;
        this.floorId = floorId;
        this.floorNumber = floorNumber;
        this.spotCode = Objects.requireNonNull(spotCode, "Spot code must not be null").trim().toUpperCase();
        this.spotType = Objects.requireNonNull(spotType, "Spot type must not be null");
        this.status = Objects.requireNonNull(status, "Spot status must not be null");
    }

    public abstract boolean canFit(Vehicle vehicle);

    public abstract RateType getDefaultRateType();

    public BigDecimal getChargerKw() {
        return null;
    }

    public long getId() {
        return id;
    }

    public long getFloorId() {
        return floorId;
    }

    public int getFloorNumber() {
        return floorNumber;
    }

    public String getSpotCode() {
        return spotCode;
    }

    public SpotType getSpotType() {
        return spotType;
    }

    public SpotStatus getStatus() {
        return status;
    }

    public void setStatus(SpotStatus status) {
        this.status = Objects.requireNonNull(status, "Spot status must not be null");
    }
}
