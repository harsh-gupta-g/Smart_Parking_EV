package com.smartparking.model;

import com.smartparking.model.enums.VehicleType;

public final class VehicleFactory {

    private VehicleFactory() {
    }

    public static Vehicle create(long id, String licensePlate, VehicleType type, boolean chargingRequested) {
        return switch (type) {
            case BIKE -> new Bike(id, licensePlate);
            case CAR -> new Car(id, licensePlate);
            case EV_CAR -> new ElectricCar(id, licensePlate, chargingRequested);
            case TRUCK -> new Truck(id, licensePlate);
        };
    }
}
