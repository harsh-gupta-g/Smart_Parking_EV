package com.smartparking.repository;

import com.smartparking.model.Vehicle;
import com.smartparking.model.enums.VehicleType;

import java.sql.Connection;

public interface VehicleRepository {

    Vehicle findOrCreate(
            Connection connection,
            String licensePlate,
            VehicleType vehicleType,
            boolean chargingRequested
    );
}
