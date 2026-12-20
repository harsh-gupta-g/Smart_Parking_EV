package com.smartparking.model;

import com.smartparking.model.enums.VehicleType;

public class Truck extends Vehicle {

    public Truck(long id, String licensePlate) {
        super(id, licensePlate, VehicleType.TRUCK);
    }
}
