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
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.util.Optional;

public class JdbcVehicleRepository implements VehicleRepository {

    private static final String FIND_BY_PLATE_FOR_UPDATE_SQL =
            "SELECT id, license_plate, vehicle_type FROM vehicles WHERE license_plate = ? FOR UPDATE";

    private static final String INSERT_VEHICLE_SQL =
            "INSERT INTO vehicles (license_plate, vehicle_type) VALUES (?, ?)";

    @Override
    public Vehicle findOrCreate(
            Connection connection,
            String licensePlate,
            VehicleType vehicleType,
            boolean chargingRequested
    ) {
        Optional<Vehicle> existingVehicle = findByPlateForUpdate(connection, licensePlate, chargingRequested);
        if (existingVehicle.isPresent()) {
            return existingVehicle.get();
        }

        try (PreparedStatement insertStatement =
                     connection.prepareStatement(INSERT_VEHICLE_SQL, Statement.RETURN_GENERATED_KEYS)) {
            insertStatement.setString(1, licensePlate);
            insertStatement.setString(2, vehicleType.name());
            insertStatement.executeUpdate();
            try (ResultSet generatedKeys = insertStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return VehicleFactory.create(
                            generatedKeys.getLong(1),
                            licensePlate,
                            vehicleType,
                            chargingRequested
                    );
                }
                throw new DatabaseException("Inserting vehicle did not return generated id", null);
            }
        } catch (SQLIntegrityConstraintViolationException duplicateKeyException) {
            return findByPlateForUpdate(connection, licensePlate, chargingRequested)
                    .orElseThrow(() -> new DatabaseException(
                            "Vehicle disappeared after concurrent insert for " + licensePlate,
                            duplicateKeyException
                    ));
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to find or create vehicle " + licensePlate, sqlException);
        }
    }

    private Optional<Vehicle> findByPlateForUpdate(
            Connection connection,
            String licensePlate,
            boolean chargingRequested
    ) {
        try (PreparedStatement selectStatement = connection.prepareStatement(FIND_BY_PLATE_FOR_UPDATE_SQL)) {
            selectStatement.setString(1, licensePlate);
            try (ResultSet resultSet = selectStatement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                VehicleType storedVehicleType = VehicleType.valueOf(resultSet.getString("vehicle_type"));
                return Optional.of(VehicleFactory.create(
                        resultSet.getLong("id"),
                        resultSet.getString("license_plate"),
                        storedVehicleType,
                        chargingRequested
                ));
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to lock vehicle " + licensePlate, sqlException);
        }
    }
}
