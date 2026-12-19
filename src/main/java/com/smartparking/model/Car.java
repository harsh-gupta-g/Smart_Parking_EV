package com.smartparking.model;

import com.smartparking.model.enums.VehicleType;

public class Car extends Vehicle {

    public Car(long id, String licensePlate) {
        super(id, licensePlate, VehicleType.CAR);
    }
}
