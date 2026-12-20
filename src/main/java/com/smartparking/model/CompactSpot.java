package com.smartparking.model;

import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.VehicleType;

public class CompactSpot extends ParkingSpot {

    public CompactSpot(long id, long floorId, int floorNumber, String spotCode, SpotStatus status) {
        super(id, floorId, floorNumber, spotCode, SpotType.COMPACT, status);
    }

    @Override
    public boolean canFit(Vehicle vehicle) {
        if (vehicle == null) {
            return false;
        }
        return vehicle.getType() == VehicleType.BIKE
                || vehicle.getType() == VehicleType.CAR
                || vehicle.getType() == VehicleType.EV_CAR;
    }

    @Override
    public RateType getDefaultRateType() {
        return RateType.COMPACT;
    }
}
