package com.smartparking.model;

import com.smartparking.model.enums.VehicleType;

public class Bike extends Vehicle {

    public Bike(long id, String licensePlate) {
        super(id, licensePlate, VehicleType.BIKE);
    }
}
