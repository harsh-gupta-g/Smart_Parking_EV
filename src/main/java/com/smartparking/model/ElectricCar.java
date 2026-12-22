package com.smartparking.model;

import com.smartparking.model.enums.VehicleType;

public class ElectricCar extends Vehicle {

    private final boolean chargingRequested;

    public ElectricCar(long id, String licensePlate, boolean chargingRequested) {
        super(id, licensePlate, VehicleType.EV_CAR);
        this.chargingRequested = chargingRequested;
    }

    @Override
    public boolean requiresCharging() {
        return chargingRequested;
    }
}
