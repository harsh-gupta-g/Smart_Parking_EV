package com.smartparking.repository;

import com.smartparking.model.ParkingSpot;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;

import java.math.BigDecimal;
import java.sql.Connection;
import java.util.List;
import java.util.Optional;

public interface ParkingSpotRepository {

    List<ParkingSpot> findAllOrdered();

    List<ParkingSpot> findAllOrdered(Connection connection);

    Optional<ParkingSpot> findBySpotCode(String spotCode);

    Optional<ParkingSpot> findBySpotCodeForUpdate(Connection connection, String spotCode);

    Optional<ParkingSpot> findByIdForUpdate(Connection connection, long spotId);

    ParkingSpot save(
            Connection connection,
            long floorId,
            int floorNumber,
            String spotCode,
            SpotType spotType,
            BigDecimal chargerKw
    );

    void updateStatus(Connection connection, long spotId, SpotStatus newStatus);
}
