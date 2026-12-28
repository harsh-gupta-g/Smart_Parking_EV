package com.smartparking.service;

import com.smartparking.config.TransactionRunner;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.EvWaitlistEntry;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingSpotFactory;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.RelocationResult;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.TicketSpotSegment;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.TicketStatus;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.model.enums.WaitlistStatus;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.EvWaitlistRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.TariffRepository;
import com.smartparking.repository.TicketSegmentRepository;
import com.smartparking.strategy.allocation.NearestSpotAllocationStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class EvWaitlistServiceTest {

    private Map<Long, ParkingSpot> spotsById;
    private Map<Long, ParkingTicket> ticketsById;
    private List<TicketSpotSegment> segments;
    private List<ChargingSession> sessions;
    private List<EvWaitlistEntry> waitlistEntries;
    private EvWaitlistService waitlistService;

    @BeforeEach
    void setUp() {
        spotsById = new LinkedHashMap<>();
        ticketsById = new LinkedHashMap<>();
        segments = new ArrayList<>();
        sessions = new ArrayList<>();
        waitlistEntries = new ArrayList<>();

        TransactionRunner transactionRunner = new DirectTransactionRunner();
        ParkingSpotRepository spotRepository = new LocalSpotRepository();
        ParkingTicketRepository ticketRepository = new LocalTicketRepository();
        ChargingSessionRepository sessionRepository = new LocalSessionRepository();
        EvWaitlistRepository waitlistRepository = new LocalWaitlistRepository();
        TicketSegmentRepository segmentRepository = new LocalSegmentRepository();
        TariffRepository tariffRepository = new LocalTariffRepository();
        AuditLogRepository auditLogRepository = new LocalAuditRepository();

        ChargingService chargingService = new ChargingService(
                ticketRepository,
                spotRepository,
                sessionRepository,
                tariffRepository,
                auditLogRepository,
                transactionRunner
        );
        waitlistService = new EvWaitlistService(
                waitlistRepository,
                ticketRepository,
                spotRepository,
                sessionRepository,
                segmentRepository,
                tariffRepository,
                auditLogRepository,
                chargingService,
                new NearestSpotAllocationStrategy(),
                transactionRunner
        );
    }

    @Test
    void promoteNextWaitlistedToEvBayShouldCloseStagingSegmentAndOpenEvBaySegment() throws SpotOperationException {
        spotsById.put(1L, ParkingSpotFactory.create(
                1L, 1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.OCCUPIED, null
        ));
        spotsById.put(2L, ParkingSpotFactory.create(
                2L, 1L, 1, "F1-EV01", SpotType.EV_CHARGING, SpotStatus.AVAILABLE, new BigDecimal("22.0")
        ));

        LocalDateTime entryTime = LocalDateTime.now().minusMinutes(40);
        ticketsById.put(10L, new ParkingTicket(
                10L, "TKT-20261227-0001", 1L, "KA01EV1111", VehicleType.EV_CAR,
                1L, "F1-C01", SpotType.COMPACT, 1, RateType.COMPACT,
                BigDecimal.ONE, false, entryTime, null, TicketStatus.ACTIVE, 2L
        ));
        segments.add(new TicketSpotSegment(1L, 10L, 1L, RateType.COMPACT, entryTime, null));
        waitlistEntries.add(new EvWaitlistEntry(
                1L, 10L, "TKT-20261227-0001", "KA01EV1111", 1L, "F1-C01",
                entryTime, null, WaitlistStatus.WAITING
        ));

        RelocationResult result = waitlistService.promoteNextWaitlistedToEvBay("op1");

        assertEquals("F1-C01", result.fromSpotCode());
        assertEquals("F1-EV01", result.toSpot().getSpotCode());
        assertEquals(2, segments.size());
        assertNotNull(segments.get(0).endTime());
        assertEquals(RateType.COMPACT, segments.get(0).rateType());
        assertEquals(RateType.EV_BAY, segments.get(1).rateType());
        assertEquals(SpotStatus.AVAILABLE, spotsById.get(1L).getStatus());
        assertEquals(SpotStatus.OCCUPIED, spotsById.get(2L).getStatus());
    }

    @Test
    void relocateChargedEvToStandardSpotShouldCloseEvSegmentAndOpenNewStandardSegment()
            throws ValidationException, SpotOperationException {
        spotsById.put(2L, ParkingSpotFactory.create(
                2L, 1L, 1, "F1-EV01", SpotType.EV_CHARGING, SpotStatus.OCCUPIED, new BigDecimal("22.0")
        ));
        spotsById.put(3L, ParkingSpotFactory.create(
                3L, 1L, 1, "F1-L01", SpotType.LARGE, SpotStatus.AVAILABLE, null
        ));

        LocalDateTime entryTime = LocalDateTime.now().minusHours(2);
        LocalDateTime chargeEndTime = LocalDateTime.now().minusMinutes(25);
        ticketsById.put(20L, new ParkingTicket(
                20L, "TKT-20261227-0002", 2L, "KA01EV2222", VehicleType.EV_CAR,
                2L, "F1-EV01", SpotType.EV_CHARGING, 1, RateType.EV_BAY,
                BigDecimal.ONE, false, entryTime, null, TicketStatus.ACTIVE, 2L
        ));
        segments.add(new TicketSpotSegment(1L, 20L, 2L, RateType.EV_BAY, entryTime, null));
        sessions.add(new ChargingSession(
                1L, 20L, 2L, "F1-EV01", new BigDecimal("22.0"), new BigDecimal("12.00"),
                entryTime, chargeEndTime, new BigDecimal("30.00"), new BigDecimal("360.00"),
                0, BigDecimal.ZERO, ChargingStatus.STOPPED
        ));

        RelocationResult result = waitlistService.relocateChargedEvToStandardSpot("op1", "TKT-20261227-0002");

        assertEquals("F1-L01", result.toSpot().getSpotCode());
        assertEquals(2, segments.size());
        assertNotNull(segments.get(0).endTime());
        assertEquals(RateType.EV_BAY, segments.get(0).rateType());
        assertEquals(RateType.COMPACT, segments.get(1).rateType());
        assertEquals(10L, result.accruedIdleMinutes());
        assertEquals(new BigDecimal("20.00"), result.accruedIdleFee());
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

    private final class LocalSpotRepository implements ParkingSpotRepository {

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
                Connection connection, long floorId, int floorNumber, String spotCode,
                SpotType spotType, BigDecimal chargerKw
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void updateStatus(Connection connection, long spotId, SpotStatus newStatus) {
            spotsById.get(spotId).setStatus(newStatus);
        }
    }

    private final class LocalTicketRepository implements ParkingTicketRepository {

        @Override
        public Optional<ParkingTicket> findActiveByPlate(String licensePlate) {
            return ticketsById.values().stream()
                    .filter(ticket -> ticket.getLicensePlate().equals(licensePlate))
                    .findFirst();
        }

        @Override
        public Optional<ParkingTicket> findActiveByPlate(Connection connection, String licensePlate) {
            return findActiveByPlate(licensePlate);
        }

        @Override
        public Optional<ParkingTicket> findActiveByCodeOrPlate(String ticketCodeOrPlate) {
            return ticketsById.values().stream()
                    .filter(ticket -> ticket.getTicketCode().equals(ticketCodeOrPlate)
                            || ticket.getLicensePlate().equals(ticketCodeOrPlate))
                    .findFirst();
        }

        @Override
        public Optional<ParkingTicket> findActiveByCodeOrPlateForUpdate(
                Connection connection, String ticketCodeOrPlate
        ) {
            return findActiveByCodeOrPlate(ticketCodeOrPlate);
        }

        @Override
        public List<ParkingTicket> findAllActive() {
            return new ArrayList<>(ticketsById.values());
        }

        @Override
        public String generateNextTicketCode(Connection connection, LocalDate entryDate) {
            return "TKT";
        }

        @Override
        public ParkingTicket save(Connection connection, ParkingTicket ticketDraft) {
            return ticketDraft;
        }

        @Override
        public void markCompleted(Connection connection, long ticketId, LocalDateTime exitTime) {
        }

        @Override
        public void updateSpotAndRate(Connection connection, long ticketId, long newSpotId, RateType newRateType) {
            ParkingTicket existing = ticketsById.get(ticketId);
            ParkingSpot newSpot = spotsById.get(newSpotId);
            ticketsById.put(ticketId, new ParkingTicket(
                    existing.getId(), existing.getTicketCode(), existing.getVehicleId(),
                    existing.getLicensePlate(), existing.getVehicleType(),
                    newSpot.getId(), newSpot.getSpotCode(), newSpot.getSpotType(), newSpot.getFloorNumber(),
                    newRateType, existing.getSurgeMultiplier(), existing.isPassApplied(),
                    existing.getEntryTime(), existing.getExitTime(), existing.getStatus(),
                    existing.getCreatedByUserId()
            ));
        }
    }

    private final class LocalSessionRepository implements ChargingSessionRepository {

        private long sequence = 1L;

        @Override
        public List<ChargingSession> findByTicketId(long ticketId) {
            return sessions.stream().filter(session -> session.getTicketId() == ticketId).toList();
        }

        @Override
        public List<ChargingSession> findByTicketIdForUpdate(Connection connection, long ticketId) {
            return findByTicketId(ticketId);
        }

        @Override
        public Optional<ChargingSession> findActiveByTicketIdForUpdate(Connection connection, long ticketId) {
            return sessions.stream()
                    .filter(session -> session.getTicketId() == ticketId
                            && session.getStatus() == ChargingStatus.CHARGING)
                    .findFirst();
        }

        @Override
        public ChargingSession save(Connection connection, ChargingSession sessionDraft) {
            ChargingSession savedSession = new ChargingSession(
                    sequence++, sessionDraft.getTicketId(), sessionDraft.getSpotId(), sessionDraft.getSpotCode(),
                    sessionDraft.getChargerKw(), sessionDraft.getRatePerKwh(), sessionDraft.getStartTime(),
                    sessionDraft.getEndTime(), sessionDraft.getKwhConsumed(), sessionDraft.getEnergyFee(),
                    sessionDraft.getIdleMinutesBilled(), sessionDraft.getIdleFee(), sessionDraft.getStatus()
            );
            sessions.add(savedSession);
            return savedSession;
        }

        @Override
        public void stopSession(
                Connection connection, long sessionId, LocalDateTime endTime,
                BigDecimal kwhConsumed, BigDecimal energyFee
        ) {
        }

        @Override
        public void updateIdleCharges(
                Connection connection, long sessionId, int idleMinutesBilled, BigDecimal idleFee
        ) {
            for (int index = 0; index < sessions.size(); index++) {
                ChargingSession session = sessions.get(index);
                if (session.getId() == sessionId) {
                    sessions.set(index, new ChargingSession(
                            session.getId(), session.getTicketId(), session.getSpotId(), session.getSpotCode(),
                            session.getChargerKw(), session.getRatePerKwh(), session.getStartTime(),
                            session.getEndTime(), session.getKwhConsumed(), session.getEnergyFee(),
                            idleMinutesBilled, idleFee, session.getStatus()
                    ));
                }
            }
        }
    }

    private final class LocalWaitlistRepository implements EvWaitlistRepository {

        @Override
        public List<EvWaitlistEntry> findAllWaitingOrdered() {
            return waitlistEntries.stream().filter(entry -> entry.getStatus() == WaitlistStatus.WAITING).toList();
        }

        @Override
        public Optional<EvWaitlistEntry> findHeadWaitingForUpdate(Connection connection) {
            return waitlistEntries.stream().filter(entry -> entry.getStatus() == WaitlistStatus.WAITING).findFirst();
        }

        @Override
        public Optional<EvWaitlistEntry> findWaitingByTicketIdForUpdate(Connection connection, long ticketId) {
            return Optional.empty();
        }

        @Override
        public int countWaiting(Connection connection) {
            return findAllWaitingOrdered().size();
        }

        @Override
        public EvWaitlistEntry save(
                Connection connection, long ticketId, String ticketCode, String licensePlate,
                long currentSpotId, String currentSpotCode, LocalDateTime queuedAt
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void markPromoted(Connection connection, long waitlistId, LocalDateTime promotedAt) {
            for (int index = 0; index < waitlistEntries.size(); index++) {
                EvWaitlistEntry entry = waitlistEntries.get(index);
                if (entry.getId() == waitlistId) {
                    waitlistEntries.set(index, new EvWaitlistEntry(
                            entry.getId(), entry.getTicketId(), entry.getTicketCode(), entry.getLicensePlate(),
                            entry.getCurrentSpotId(), entry.getCurrentSpotCode(), entry.getQueuedAt(),
                            promotedAt, WaitlistStatus.PROMOTED
                    ));
                }
            }
        }

        @Override
        public void markCancelledByTicketId(Connection connection, long ticketId) {
        }
    }

    private final class LocalSegmentRepository implements TicketSegmentRepository {

        private long sequence = 2L;

        @Override
        public List<TicketSpotSegment> findByTicketId(long ticketId) {
            return segments.stream().filter(segment -> segment.ticketId() == ticketId).toList();
        }

        @Override
        public List<TicketSpotSegment> findByTicketIdForUpdate(Connection connection, long ticketId) {
            return findByTicketId(ticketId);
        }

        @Override
        public TicketSpotSegment openSegment(
                Connection connection, long ticketId, long spotId, TariffConfig tariffSnapshot, LocalDateTime startTime
        ) {
            TicketSpotSegment segment = new TicketSpotSegment(
                    sequence++,
                    ticketId,
                    spotId,
                    tariffSnapshot.getRateType(),
                    tariffSnapshot.getBaseFirst2Hrs(),
                    tariffSnapshot.getExtraPerHour(),
                    tariffSnapshot.getWeekendFlatRate(),
                    startTime,
                    null
            );
            segments.add(segment);
            return segment;
        }

        @Override
        public void closeOpenSegments(Connection connection, long ticketId, LocalDateTime endTime) {
            for (int index = 0; index < segments.size(); index++) {
                TicketSpotSegment segment = segments.get(index);
                if (segment.ticketId() == ticketId && segment.endTime() == null) {
                    segments.set(index, new TicketSpotSegment(
                            segment.id(),
                            segment.ticketId(),
                            segment.spotId(),
                            segment.rateType(),
                            segment.baseFirst2Hrs(),
                            segment.extraPerHour(),
                            segment.weekendFlatRate(),
                            segment.startTime(),
                            endTime
                    ));
                }
            }
        }
    }

    private static final class LocalTariffRepository implements TariffRepository {

        @Override
        public Optional<TariffConfig> findByRateType(RateType rateType) {
            if (rateType == RateType.COMPACT) {
                return Optional.of(new TariffConfig(
                        1L, RateType.COMPACT,
                        new BigDecimal("40.00"), new BigDecimal("20.00"), new BigDecimal("120.00"),
                        BigDecimal.ZERO, 15, BigDecimal.ZERO
                ));
            }
            return Optional.of(new TariffConfig(
                    4L, rateType,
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

    private static final class LocalAuditRepository implements AuditLogRepository {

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
