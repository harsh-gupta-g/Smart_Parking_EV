package com.smartparking.repository.jdbc;

import com.smartparking.exception.DatabaseException;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleFactory;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.repository.VehicleRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class JdbcVehicleRepository implements VehicleRepository {

    private static final String UPSERT_VEHICLE_SQL = """
            INSERT INTO vehicles (license_plate, vehicle_type)
            VALUES (?, ?)
            ON DUPLICATE KEY UPDATE
                id = LAST_INSERT_ID(id),
                vehicle_type = VALUES(vehicle_type)
            """;

    @Override
    public Vehicle findOrCreate(
            Connection connection,
            String licensePlate,
            VehicleType vehicleType,
            boolean chargingRequested
    ) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(UPSERT_VEHICLE_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setString(1, licensePlate);
            preparedStatement.setString(2, vehicleType.name());
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return VehicleFactory.create(
                            generatedKeys.getLong(1),
                            licensePlate,
                            vehicleType,
                            chargingRequested
                    );
                }
                throw new DatabaseException("Upserting vehicle did not return generated id", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to upsert vehicle " + licensePlate, sqlException);
        }
    }
}
