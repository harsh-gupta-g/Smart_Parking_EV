package com.smartparking.model;

import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.VehicleType;

import java.math.BigDecimal;
import java.util.Objects;

public class EVChargingSpot extends ParkingSpot {

    private final BigDecimal chargerKw;

    public EVChargingSpot(
            long id,
            long floorId,
            int floorNumber,
            String spotCode,
            SpotStatus status,
            BigDecimal chargerKw
    ) {
        super(id, floorId, floorNumber, spotCode, SpotType.EV_CHARGING, status);
        Objects.requireNonNull(chargerKw, "EV spot must specify charger kW");
        if (chargerKw.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Charger kW must be positive");
        }
        this.chargerKw = chargerKw;
    }

    @Override
    public boolean canFit(Vehicle vehicle) {
        return vehicle != null && vehicle.getType() == VehicleType.EV_CAR;
    }

    @Override
    public RateType getDefaultRateType() {
        return RateType.EV_BAY;
    }

    @Override
    public BigDecimal getChargerKw() {
        return chargerKw;
    }
}
