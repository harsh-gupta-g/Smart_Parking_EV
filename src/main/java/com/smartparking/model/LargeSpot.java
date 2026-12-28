package com.smartparking.model;

import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.VehicleType;

public class LargeSpot extends ParkingSpot {

    public LargeSpot(long id, long floorId, int floorNumber, String spotCode, SpotStatus status) {
        super(id, floorId, floorNumber, spotCode, SpotType.LARGE, status);
    }

    @Override
    public boolean canFit(Vehicle vehicle) {
        if (vehicle == null) {
            return false;
        }
        return vehicle.getType() == VehicleType.BIKE
                || vehicle.getType() == VehicleType.CAR
                || vehicle.getType() == VehicleType.EV_CAR
                || vehicle.getType() == VehicleType.TRUCK;
    }

    @Override
    public RateType getDefaultRateType() {
        return RateType.LARGE;
    }
}
