package com.smartparking.service;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.Floor;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.FloorRepository;
import com.smartparking.repository.ParkingSpotRepository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class FacilityService {

    private final FloorRepository floorRepository;
    private final ParkingSpotRepository spotRepository;
    private final AuditLogRepository auditLogRepository;

    public FacilityService(
            FloorRepository floorRepository,
            ParkingSpotRepository spotRepository,
            AuditLogRepository auditLogRepository
    ) {
        this.floorRepository = Objects.requireNonNull(floorRepository);
        this.spotRepository = Objects.requireNonNull(spotRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
    }

    public List<Floor> getAllFloors() {
        return floorRepository.findAllOrdered();
    }

    public Map<Floor, List<ParkingSpot>> getFloorOccupancyMap() {
        List<Floor> floors = floorRepository.findAllOrdered();
        List<ParkingSpot> allSpots = spotRepository.findAllOrdered();

        Map<Long, List<ParkingSpot>> spotsByFloorId = new LinkedHashMap<>();
        for (Floor floor : floors) {
            spotsByFloorId.put(floor.getId(), new ArrayList<>());
        }
        for (ParkingSpot spot : allSpots) {
            spotsByFloorId.computeIfAbsent(spot.getFloorId(), floorIdKey -> new ArrayList<>()).add(spot);
        }

        Map<Floor, List<ParkingSpot>> occupancyMap = new LinkedHashMap<>();
        for (Floor floor : floors) {
            occupancyMap.put(floor, spotsByFloorId.getOrDefault(floor.getId(), List.of()));
        }
        return occupancyMap;
    }

    public Floor addFloor(String actorUsername, int floorNumber, String floorName)
            throws ValidationException, SpotOperationException {
        if (floorNumber < 1) {
            throw new ValidationException("Floor number must be 1 or greater.");
        }
        if (floorName == null || floorName.isBlank()) {
            throw new ValidationException("Floor name cannot be blank.");
        }
        if (floorRepository.findByFloorNumber(floorNumber).isPresent()) {
            throw new SpotOperationException("Floor " + floorNumber + " already exists.");
        }

        String trimmedName = floorName.trim();
        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Floor createdFloor = floorRepository.save(connection, floorNumber, trimmedName);
                auditLogRepository.log(
                        connection,
                        actorUsername,
                        "ADD_FLOOR",
                        "FLOOR-" + floorNumber,
                        "Added floor: " + trimmedName
                );
                connection.commit();
                return createdFloor;
            } catch (RuntimeException runtimeException) {
                connection.rollback();
                throw runtimeException;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while adding floor", sqlException);
        }
    }

    public ParkingSpot addSpot(
            String actorUsername,
            int floorNumber,
            String rawSpotCode,
            SpotType spotType,
            BigDecimal chargerKw
    ) throws ValidationException, SpotOperationException {
        if (rawSpotCode == null || rawSpotCode.isBlank()) {
            throw new ValidationException("Spot code cannot be blank.");
        }
        String spotCode = rawSpotCode.trim().toUpperCase();

        if (spotType == SpotType.EV_CHARGING) {
            if (chargerKw == null || chargerKw.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ValidationException("EV_CHARGING spots require a positive charger kW rating.");
            }
        } else if (chargerKw != null) {
            throw new ValidationException("Only EV_CHARGING spots may have a charger kW rating.");
        }

        Floor floor = floorRepository.findByFloorNumber(floorNumber)
                .orElseThrow(() -> new SpotOperationException("Floor " + floorNumber + " does not exist."));

        if (spotRepository.findBySpotCode(spotCode).isPresent()) {
            throw new SpotOperationException("Spot code '" + spotCode + "' already exists.");
        }

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ParkingSpot savedSpot = spotRepository.save(
                        connection,
                        floor.getId(),
                        floor.getFloorNumber(),
                        spotCode,
                        spotType,
                        chargerKw
                );
                String details = spotType == SpotType.EV_CHARGING
                        ? String.format("Type=%s, Charger=%.1f kW, Floor=%d", spotType, chargerKw, floorNumber)
                        : String.format("Type=%s, Floor=%d", spotType, floorNumber);
                auditLogRepository.log(connection, actorUsername, "ADD_SPOT", spotCode, details);
                connection.commit();
                return savedSpot;
            } catch (RuntimeException runtimeException) {
                connection.rollback();
                throw runtimeException;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while adding spot", sqlException);
        }
    }

    public SpotStatus toggleMaintenance(String actorUsername, String rawSpotCode)
            throws ValidationException, SpotOperationException {
        if (rawSpotCode == null || rawSpotCode.isBlank()) {
            throw new ValidationException("Spot code cannot be blank.");
        }
        String spotCode = rawSpotCode.trim().toUpperCase();

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ParkingSpot spot = spotRepository.findBySpotCodeForUpdate(connection, spotCode)
                        .orElseThrow(() -> new SpotOperationException("Spot '" + spotCode + "' not found."));

                if (spot.getStatus() == SpotStatus.OCCUPIED) {
                    throw new SpotOperationException(
                            "Cannot change maintenance status while spot '" + spotCode + "' is OCCUPIED."
                    );
                }

                SpotStatus nextStatus = spot.getStatus() == SpotStatus.MAINTENANCE
                        ? SpotStatus.AVAILABLE
                        : SpotStatus.MAINTENANCE;

                spotRepository.updateStatus(connection, spot.getId(), nextStatus);
                auditLogRepository.log(
                        connection,
                        actorUsername,
                        "MAINT_TOGGLE",
                        spotCode,
                        spot.getStatus() + " -> " + nextStatus
                );
                connection.commit();
                return nextStatus;
            } catch (SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while toggling maintenance", sqlException);
        }
    }

    public List<String> getRecentAuditLogs(int limit) {
        return auditLogRepository.findRecentFormatted(limit);
    }
}
