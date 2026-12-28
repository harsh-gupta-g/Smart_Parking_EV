package com.smartparking.repository;

import com.smartparking.model.MonthlyPass;

import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MonthlyPassRepository {

    Optional<MonthlyPass> findActiveByPlate(String licensePlate, LocalDate targetDate);

    List<MonthlyPass> findAllOrdered();

    List<MonthlyPass> findActiveByPlateForUpdate(Connection connection, String licensePlate);

    MonthlyPass upsertPass(
            Connection connection,
            String licensePlate,
            String holderName,
            LocalDate validFrom,
            LocalDate validUntil
    );

    boolean deactivateByPlate(Connection connection, String licensePlate);
}
