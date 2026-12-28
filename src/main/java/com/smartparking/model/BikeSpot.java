package com.smartparking.model;

import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.VehicleType;

public class BikeSpot extends ParkingSpot {

    public BikeSpot(long id, long floorId, int floorNumber, String spotCode, SpotStatus status) {
        super(id, floorId, floorNumber, spotCode, SpotType.BIKE, status);
    }

    @Override
    public boolean canFit(Vehicle vehicle) {
        return vehicle != null && vehicle.getType() == VehicleType.BIKE;
    }

    @Override
    public RateType getDefaultRateType() {
        return RateType.BIKE;
    }
}
