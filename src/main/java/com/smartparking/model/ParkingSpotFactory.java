package com.smartparking.model;

import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;

import java.math.BigDecimal;

public final class ParkingSpotFactory {

    private ParkingSpotFactory() {
    }

    public static ParkingSpot create(
            long id,
            long floorId,
            int floorNumber,
            String spotCode,
            SpotType spotType,
            SpotStatus status,
            BigDecimal chargerKw
    ) {
        return switch (spotType) {
            case BIKE -> new BikeSpot(id, floorId, floorNumber, spotCode, status);
            case COMPACT -> new CompactSpot(id, floorId, floorNumber, spotCode, status);
            case LARGE -> new LargeSpot(id, floorId, floorNumber, spotCode, status);
            case EV_CHARGING -> new EVChargingSpot(id, floorId, floorNumber, spotCode, status, chargerKw);
        };
    }
}
