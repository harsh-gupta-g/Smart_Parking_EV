package com.smartparking.service;

import com.smartparking.config.TransactionRunner;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.Floor;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingSpotFactory;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.FloorRepository;
import com.smartparking.repository.ParkingSpotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FacilityServiceTest {

    private InMemoryFloorRepository floorRepository;
    private InMemoryParkingSpotRepository spotRepository;
    private InMemoryAuditLogRepository auditLogRepository;
    private FacilityService facilityService;

    @BeforeEach
    void setUp() {
        floorRepository = new InMemoryFloorRepository();
        spotRepository = new InMemoryParkingSpotRepository();
        auditLogRepository = new InMemoryAuditLogRepository();
        TransactionRunner directTransactionRunner = new DirectTransactionRunner();
        facilityService = new FacilityService(
                floorRepository,
                spotRepository,
                auditLogRepository,
                directTransactionRunner
        );
    }

    @Test
    void addFloorShouldCreateFloorAndRecordAuditLog() throws ValidationException, SpotOperationException {
        Floor createdFloor = facilityService.addFloor("admin", 1, "  Ground Level  ");

        assertEquals(1, createdFloor.getFloorNumber());
        assertEquals("Ground Level", createdFloor.getName());
        assertEquals(1, auditLogRepository.entries.size());
        assertTrue(auditLogRepository.entries.get(0).contains("ADD_FLOOR"));
    }

    @Test
    void addFloorShouldRejectExistingFloorNumber() throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground Level");

        SpotOperationException exception = assertThrows(
                SpotOperationException.class,
                () -> facilityService.addFloor("admin", 1, "Duplicate Floor")
        );
        assertTrue(exception.getMessage().contains("already exists"));
    }

    @Test
    void addFloorShouldRejectNonPositiveFloorNumberAndBlankName() {
        assertThrows(ValidationException.class, () -> facilityService.addFloor("admin", 0, "Basement"));
        assertThrows(ValidationException.class, () -> facilityService.addFloor("admin", 1, "   "));
    }

    @Test
    void addSpotShouldRejectBlankSpotCode() throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground");

        assertThrows(
                ValidationException.class,
                () -> facilityService.addSpot("admin", 1, "   ", SpotType.COMPACT, null)
        );
        assertThrows(
                ValidationException.class,
                () -> facilityService.addSpot("admin", 1, null, SpotType.COMPACT, null)
        );
    }

    @Test
    void addSpotShouldRejectEvSpotWithNullOrZeroChargerKw() throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground");

        assertThrows(
                ValidationException.class,
                () -> facilityService.addSpot("admin", 1, "F1-EV01", SpotType.EV_CHARGING, null)
        );
        assertThrows(
                ValidationException.class,
                () -> facilityService.addSpot("admin", 1, "F1-EV01", SpotType.EV_CHARGING, BigDecimal.ZERO)
        );
    }

    @Test
    void addSpotShouldRejectCompactSpotWithChargerKw() throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground");

        ValidationException exception = assertThrows(
                ValidationException.class,
                () -> facilityService.addSpot("admin", 1, "F1-C01", SpotType.COMPACT, new BigDecimal("7.4"))
        );
        assertTrue(exception.getMessage().contains("EV_CHARGING"));
    }

    @Test
    void addSpotShouldRejectDuplicateNormalizedSpotCode() throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground");
        facilityService.addSpot("admin", 1, "f1-c01", SpotType.COMPACT, null);

        SpotOperationException exception = assertThrows(
                SpotOperationException.class,
                () -> facilityService.addSpot("admin", 1, " F1-C01 ", SpotType.COMPACT, null)
        );
        assertTrue(exception.getMessage().contains("already exists"));
    }

    @Test
    void addSpotShouldSaveEvSpotAndWriteAuditLog() throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground");

        ParkingSpot savedSpot = facilityService.addSpot(
                "admin",
                1,
                " f1-ev01 ",
                SpotType.EV_CHARGING,
                new BigDecimal("22.0")
        );

        assertEquals("F1-EV01", savedSpot.getSpotCode());
        assertEquals(SpotType.EV_CHARGING, savedSpot.getSpotType());
        assertEquals(0, new BigDecimal("22.0").compareTo(savedSpot.getChargerKw()));
        assertEquals(2, auditLogRepository.entries.size());
        assertTrue(auditLogRepository.entries.get(1).contains("ADD_SPOT"));
    }

    @Test
    void toggleMaintenanceShouldRejectOccupiedSpot() throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground");
        ParkingSpot spot = facilityService.addSpot("admin", 1, "F1-C01", SpotType.COMPACT, null);
        spotRepository.updateStatus(null, spot.getId(), SpotStatus.OCCUPIED);

        SpotOperationException exception = assertThrows(
                SpotOperationException.class,
                () -> facilityService.toggleMaintenance("admin", "f1-c01")
        );
        assertTrue(exception.getMessage().contains("OCCUPIED"));
    }

    @Test
    void toggleMaintenanceShouldSwitchAvailableToMaintenanceAndBack()
            throws ValidationException, SpotOperationException {
        facilityService.addFloor("admin", 1, "Ground");
        facilityService.addSpot("admin", 1, "F1-C01", SpotType.COMPACT, null);

        SpotStatus firstStatus = facilityService.toggleMaintenance("admin", "F1-C01");
        assertEquals(SpotStatus.MAINTENANCE, firstStatus);

        SpotStatus secondStatus = facilityService.toggleMaintenance("admin", "F1-C01");
        assertEquals(SpotStatus.AVAILABLE, secondStatus);
    }

    private static final class DirectTransactionRunner implements TransactionRunner {

        @Override
        public <R, E extends Exception> R inTransaction(TransactionCallback<R, E> callback) throws E {
            try {
                return callback.execute(null);
            } catch (SQLException sqlException) {
                throw new DatabaseException("Test transaction failure", sqlException);
            }
        }
    }

    private static final class InMemoryFloorRepository implements FloorRepository {

        private final Map<Integer, Floor> floorsByNumber = new LinkedHashMap<>();
        private long sequence = 1L;

        @Override
        public List<Floor> findAllOrdered() {
            return floorsByNumber.values().stream()
                    .sorted(Comparator.comparingInt(Floor::getFloorNumber))
                    .toList();
        }

        @Override
        public Optional<Floor> findByFloorNumber(int floorNumber) {
            return Optional.ofNullable(floorsByNumber.get(floorNumber));
        }

        @Override
        public Floor save(Connection connection, int floorNumber, String floorName) {
            Floor floor = new Floor(sequence++, floorNumber, floorName, LocalDateTime.now());
            floorsByNumber.put(floorNumber, floor);
            return floor;
        }
    }

    private static final class InMemoryParkingSpotRepository implements ParkingSpotRepository {

        private final Map<Long, ParkingSpot> spotsById = new LinkedHashMap<>();
        private long sequence = 1L;

        @Override
        public List<ParkingSpot> findAllOrdered() {
            return new ArrayList<>(spotsById.values());
        }

        @Override
        public List<ParkingSpot> findAllOrdered(Connection connection) {
            return findAllOrdered();
        }

        @Override
        public Optional<ParkingSpot> findBySpotCode(String spotCode) {
            return spotsById.values().stream()
                    .filter(spot -> spot.getSpotCode().equals(spotCode))
                    .findFirst();
        }

        @Override
        public Optional<ParkingSpot> findBySpotCodeForUpdate(Connection connection, String spotCode) {
            return findBySpotCode(spotCode);
        }

        @Override
        public Optional<ParkingSpot> findByIdForUpdate(Connection connection, long spotId) {
            return Optional.ofNullable(spotsById.get(spotId));
        }

        @Override
        public ParkingSpot save(
                Connection connection,
                long floorId,
                int floorNumber,
                String spotCode,
                SpotType spotType,
                BigDecimal chargerKw
        ) {
            long id = sequence++;
            ParkingSpot spot = ParkingSpotFactory.create(
                    id,
                    floorId,
                    floorNumber,
                    spotCode,
                    spotType,
                    SpotStatus.AVAILABLE,
                    chargerKw
            );
            spotsById.put(id, spot);
            return spot;
        }

        @Override
        public void updateStatus(Connection connection, long spotId, SpotStatus newStatus) {
            ParkingSpot spot = spotsById.get(spotId);
            if (spot != null) {
                spot.setStatus(newStatus);
            }
        }
    }

    private static final class InMemoryAuditLogRepository implements AuditLogRepository {

        private final List<String> entries = new ArrayList<>();

        @Override
        public void log(
                Connection connection,
                String actorUsername,
                String actionType,
                String entityReference,
                String details
        ) {
            entries.add(actorUsername + "|" + actionType + "|" + entityReference + "|" + details);
        }

        @Override
        public List<String> findRecentFormatted(int limit) {
            return entries;
        }
    }
}
