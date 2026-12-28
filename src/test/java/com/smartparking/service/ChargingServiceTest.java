package com.smartparking.service;

import com.smartparking.config.TransactionRunner;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingSpotFactory;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.TicketStatus;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.TariffRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChargingServiceTest {

    private ChargingService chargingService;
    private List<ChargingSession> storedSessions;

    @BeforeEach
    void setUp() {
        storedSessions = new ArrayList<>();
        ParkingSpot evSpot = ParkingSpotFactory.create(
                1L, 1L, 1, "F1-EV01", SpotType.EV_CHARGING, SpotStatus.OCCUPIED, new BigDecimal("7.0")
        );
        ParkingTicket activeTicket = new ParkingTicket(
                10L, "TKT-20261227-0001", 1L, "KA01EV0001", VehicleType.EV_CAR,
                1L, "F1-EV01", SpotType.EV_CHARGING, 1, RateType.EV_BAY,
                BigDecimal.ONE, false, LocalDateTime.now().minusHours(1), null, TicketStatus.ACTIVE, 2L
        );
        storedSessions.add(new ChargingSession(
                1L, 10L, 1L, "F1-EV01", new BigDecimal("7.0"), new BigDecimal("12.00"),
                LocalDateTime.now().minusMinutes(60), null,
                BigDecimal.ZERO, BigDecimal.ZERO, 0, BigDecimal.ZERO, ChargingStatus.CHARGING
        ));

        ParkingTicketRepository ticketRepository = new StubTicketRepository(activeTicket);
        ParkingSpotRepository spotRepository = new StubSpotRepository(evSpot);
        ChargingSessionRepository sessionRepository = new StubSessionRepository(storedSessions);
        TariffRepository tariffRepository = new StubTariffRepository();
        AuditLogRepository auditLogRepository = new StubAuditRepository();
        TransactionRunner transactionRunner = new DirectTransactionRunner();

        chargingService = new ChargingService(
                ticketRepository,
                spotRepository,
                sessionRepository,
                tariffRepository,
                auditLogRepository,
                transactionRunner
        );
    }

    @Test
    void stopChargingShouldRejectNegativeManualKwh() {
        assertThrows(
                ValidationException.class,
                () -> chargingService.stopCharging("op1", "TKT-20261227-0001", new BigDecimal("-0.50"))
        );
    }

    @Test
    void stopChargingShouldRejectManualKwhAbovePhysicalChargerCapacity() {
        ValidationException exception = assertThrows(
                ValidationException.class,
                () -> chargingService.stopCharging("op1", "TKT-20261227-0001", new BigDecimal("2500.00"))
        );
        assertTrue(exception.getMessage().contains("exceeds maximum deliverable"));
    }

    @Test
    void stopChargingShouldAcceptValidManualKwhWithinChargerCapacity()
            throws ValidationException, SpotOperationException {
        ChargingSession stoppedSession = chargingService.stopCharging(
                "op1", "TKT-20261227-0001", new BigDecimal("6.50")
        );

        assertEquals(ChargingStatus.STOPPED, stoppedSession.getStatus());
        assertEquals(new BigDecimal("6.50"), stoppedSession.getKwhConsumed());
        assertEquals(new BigDecimal("78.00"), stoppedSession.getEnergyFee());
    }

    private static final class DirectTransactionRunner implements TransactionRunner {

        @Override
        public <R, E extends Exception> R inTransaction(TransactionCallback<R, E> callback) throws E {
            try {
                return callback.execute(null);
            } catch (SQLException sqlException) {
                throw new RuntimeException(sqlException);
            }
        }
    }

    private static final class StubTicketRepository implements ParkingTicketRepository {

        private final ParkingTicket activeTicket;

        private StubTicketRepository(ParkingTicket activeTicket) {
            this.activeTicket = activeTicket;
        }

        @Override
        public Optional<ParkingTicket> findActiveByPlate(String licensePlate) {
            return Optional.of(activeTicket);
        }

        @Override
        public Optional<ParkingTicket> findActiveByPlate(Connection connection, String licensePlate) {
            return Optional.of(activeTicket);
        }

        @Override
        public Optional<ParkingTicket> findActiveByCodeOrPlate(String ticketCodeOrPlate) {
            return Optional.of(activeTicket);
        }

        @Override
        public Optional<ParkingTicket> findActiveByCodeOrPlateForUpdate(
                Connection connection, String ticketCodeOrPlate
        ) {
            return Optional.of(activeTicket);
        }

        @Override
        public List<ParkingTicket> findAllActive() {
            return List.of(activeTicket);
        }

        @Override
        public String generateNextTicketCode(Connection connection, LocalDate entryDate) {
            return activeTicket.getTicketCode();
        }

        @Override
        public ParkingTicket save(Connection connection, ParkingTicket ticketDraft) {
            return activeTicket;
        }

        @Override
        public void markCompleted(Connection connection, long ticketId, LocalDateTime exitTime) {
        }

        @Override
        public void updateSpotAndRate(Connection connection, long ticketId, long newSpotId, RateType newRateType) {
        }
    }

    private static final class StubSpotRepository implements ParkingSpotRepository {

        private final ParkingSpot evSpot;

        private StubSpotRepository(ParkingSpot evSpot) {
            this.evSpot = evSpot;
        }

        @Override
        public List<ParkingSpot> findAllOrdered() {
            return List.of(evSpot);
        }

        @Override
        public List<ParkingSpot> findAllOrdered(Connection connection) {
            return List.of(evSpot);
        }

        @Override
        public Optional<ParkingSpot> findBySpotCode(String spotCode) {
            return Optional.of(evSpot);
        }

        @Override
        public Optional<ParkingSpot> findBySpotCodeForUpdate(Connection connection, String spotCode) {
            return Optional.of(evSpot);
        }

        @Override
        public Optional<ParkingSpot> findByIdForUpdate(Connection connection, long spotId) {
            return Optional.of(evSpot);
        }

        @Override
        public ParkingSpot save(
                Connection connection, long floorId, int floorNumber, String spotCode,
                SpotType spotType, BigDecimal chargerKw
        ) {
            return evSpot;
        }

        @Override
        public void updateStatus(Connection connection, long spotId, SpotStatus newStatus) {
        }
    }

    private static final class StubSessionRepository implements ChargingSessionRepository {

        private final List<ChargingSession> sessions;

        private StubSessionRepository(List<ChargingSession> sessions) {
            this.sessions = sessions;
        }

        @Override
        public List<ChargingSession> findByTicketId(long ticketId) {
            return sessions;
        }

        @Override
        public List<ChargingSession> findByTicketIdForUpdate(Connection connection, long ticketId) {
            return sessions;
        }

        @Override
        public Optional<ChargingSession> findActiveByTicketIdForUpdate(Connection connection, long ticketId) {
            return sessions.stream().filter(session -> session.getStatus() == ChargingStatus.CHARGING).findFirst();
        }

        @Override
        public ChargingSession save(Connection connection, ChargingSession sessionDraft) {
            sessions.add(sessionDraft);
            return sessionDraft;
        }

        @Override
        public void stopSession(
                Connection connection, long sessionId, LocalDateTime endTime,
                BigDecimal kwhConsumed, BigDecimal energyFee
        ) {
        }

        @Override
        public void updateIdleCharges(Connection connection, long sessionId, int idleMinutesBilled, BigDecimal idleFee) {
        }
    }

    private static final class StubTariffRepository implements TariffRepository {

        @Override
        public Optional<TariffConfig> findByRateType(RateType rateType) {
            return Optional.of(new TariffConfig(
                    4L, RateType.EV_BAY,
                    new BigDecimal("50.00"), new BigDecimal("25.00"), new BigDecimal("150.00"),
                    new BigDecimal("12.00"), 15, new BigDecimal("2.00")
            ));
        }

        @Override
        public List<TariffConfig> findAllOrdered() {
            return List.of();
        }

        @Override
        public void updateTariff(Connection connection, TariffConfig updatedTariff) {
        }

        @Override
        public Optional<String> getSetting(String settingKey) {
            return Optional.empty();
        }

        @Override
        public Map<String, String> findAllSettings() {
            return Map.of();
        }

        @Override
        public void upsertSetting(Connection connection, String settingKey, String settingValue) {
        }
    }

    private static final class StubAuditRepository implements AuditLogRepository {

        @Override
        public void log(
                Connection connection, String actorUsername, String actionType, String entityReference, String details
        ) {
        }

        @Override
        public List<String> findRecentFormatted(int limit) {
            return List.of();
        }
    }
}
