package com.smartparking.service;

import com.smartparking.config.TransactionRunner;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.EvBaysBusyException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.BillBreakdown;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.CheckInResult;
import com.smartparking.model.CheckOutReceipt;
import com.smartparking.model.EvWaitlistEntry;
import com.smartparking.model.MonthlyPass;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingSpotFactory;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.Payment;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.TicketSpotSegment;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleFactory;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.PaymentMethod;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.TicketStatus;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.model.enums.WaitlistStatus;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.EvWaitlistRepository;
import com.smartparking.repository.MonthlyPassRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.PaymentRepository;
import com.smartparking.repository.TariffRepository;
import com.smartparking.repository.TicketSegmentRepository;
import com.smartparking.repository.VehicleRepository;
import com.smartparking.strategy.allocation.NearestSpotAllocationStrategy;
import com.smartparking.strategy.allocation.SpotAllocationStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParkingServiceTest {

    private InMemoryVehicleRepository vehicleRepository;
    private InMemoryParkingSpotRepository spotRepository;
    private InMemoryParkingTicketRepository ticketRepository;
    private InMemoryTariffRepository tariffRepository;
    private InMemoryMonthlyPassRepository monthlyPassRepository;
    private InMemoryPaymentRepository paymentRepository;
    private InMemoryChargingSessionRepository chargingSessionRepository;
    private InMemoryEvWaitlistRepository waitlistRepository;
    private InMemoryTicketSegmentRepository segmentRepository;
    private InMemoryAuditLogRepository auditLogRepository;
    private ChargingService chargingService;
    private ParkingService parkingService;

    @BeforeEach
    void setUp() {
        vehicleRepository = new InMemoryVehicleRepository();
        spotRepository = new InMemoryParkingSpotRepository();
        ticketRepository = new InMemoryParkingTicketRepository(spotRepository);
        tariffRepository = new InMemoryTariffRepository();
        monthlyPassRepository = new InMemoryMonthlyPassRepository();
        paymentRepository = new InMemoryPaymentRepository();
        chargingSessionRepository = new InMemoryChargingSessionRepository();
        waitlistRepository = new InMemoryEvWaitlistRepository();
        segmentRepository = new InMemoryTicketSegmentRepository();
        auditLogRepository = new InMemoryAuditLogRepository();

        TransactionRunner transactionRunner = new RollbackAwareTransactionRunner(spotRepository);
        SpotAllocationStrategy allocationStrategy = new NearestSpotAllocationStrategy();
        chargingService = new ChargingService(
                ticketRepository,
                spotRepository,
                chargingSessionRepository,
                tariffRepository,
                auditLogRepository,
                transactionRunner
        );
        parkingService = new ParkingService(
                vehicleRepository,
                spotRepository,
                ticketRepository,
                tariffRepository,
                monthlyPassRepository,
                paymentRepository,
                chargingSessionRepository,
                waitlistRepository,
                segmentRepository,
                auditLogRepository,
                chargingService,
                allocationStrategy,
                transactionRunner
        );
    }

    @Test
    void checkInShouldRejectPlateThatAlreadyHasActiveTicket()
            throws ValidationException, SpotOperationException, EvBaysBusyException {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        spotRepository.addSpot(2L, 1, "F1-C02", SpotType.COMPACT, SpotStatus.AVAILABLE, null);

        parkingService.checkIn("op1", 2L, "KA01AB1234", VehicleType.CAR, false, false);

        SpotOperationException exception = assertThrows(
                SpotOperationException.class,
                () -> parkingService.checkIn("op1", 2L, "KA01AB1234", VehicleType.CAR, false, false)
        );
        assertTrue(exception.getMessage().contains("ACTIVE"));
    }

    @Test
    void checkInShouldRejectMismatchedVehicleTypeWithoutOverwritingStoredType()
            throws ValidationException, SpotOperationException, EvBaysBusyException {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        spotRepository.addSpot(2L, 1, "F1-L01", SpotType.LARGE, SpotStatus.AVAILABLE, null);

        CheckInResult firstCheckIn = parkingService.checkIn(
                "op1", 2L, "KA01AB1234", VehicleType.CAR, false, false
        );
        parkingService.checkOut("op1", 2L, firstCheckIn.ticket().getTicketCode(), PaymentMethod.CASH, null);

        SpotOperationException mismatchException = assertThrows(
                SpotOperationException.class,
                () -> parkingService.checkIn("op1", 2L, "KA01AB1234", VehicleType.TRUCK, false, false)
        );
        assertTrue(mismatchException.getMessage().contains("CAR"));
        assertEquals(VehicleType.CAR, vehicleRepository.vehiclesByPlate.get("KA01AB1234").getType());
    }

    @Test
    void checkInShouldRejectWhenLockedSpotIsNoLongerAvailable() {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        spotRepository.statusOverrideOnLockId = 1L;
        spotRepository.statusOverrideOnLock = SpotStatus.OCCUPIED;

        SpotOperationException exception = assertThrows(
                SpotOperationException.class,
                () -> parkingService.checkIn("op1", 2L, "KA01AB9999", VehicleType.CAR, false, false)
        );
        assertTrue(exception.getMessage().contains("another gate"));
    }

    @Test
    void checkInShouldApplySurgeOnlyStrictlyAboveThreshold()
            throws ValidationException, SpotOperationException, EvBaysBusyException {
        for (long index = 1; index <= 4; index++) {
            spotRepository.addSpot(index, 1, "F1-C0" + index, SpotType.COMPACT, SpotStatus.OCCUPIED, null);
        }
        spotRepository.addSpot(5L, 1, "F1-C05", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        spotRepository.addSpot(6L, 1, "F1-C06", SpotType.COMPACT, SpotStatus.AVAILABLE, null);

        CheckInResult atThresholdResult = parkingService.checkIn(
                "op1", 2L, "KA01AT8000", VehicleType.CAR, false, false
        );
        assertEquals(new BigDecimal("1.00"), atThresholdResult.ticket().getSurgeMultiplier());

        CheckInResult aboveThresholdResult = parkingService.checkIn(
                "op1", 2L, "KA01AB8001", VehicleType.CAR, false, false
        );
        assertEquals(new BigDecimal("1.25"), aboveThresholdResult.ticket().getSurgeMultiplier());
    }

    @Test
    void failureAfterSpotOccupiedShouldRollBackSpotStatus() {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        ticketRepository.failOnSave = true;

        assertThrows(
                DatabaseException.class,
                () -> parkingService.checkIn("op1", 2L, "KA01RB1234", VehicleType.CAR, false, false)
        );

        assertEquals(SpotStatus.AVAILABLE, spotRepository.spotsById.get(1L).getStatus());
        assertTrue(ticketRepository.ticketsById.isEmpty());
    }

    @Test
    void checkInWithActiveMonthlyPassShouldApplyPassWaiver()
            throws ValidationException, SpotOperationException, EvBaysBusyException {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        monthlyPassRepository.passesByPlate.put(
                "KA01MP1111",
                new MonthlyPass(1L, "KA01MP1111", "Pass Holder", LocalDate.now().minusDays(2),
                        LocalDate.now().plusDays(10), true)
        );

        CheckInResult result = parkingService.checkIn("op1", 2L, "KA01MP1111", VehicleType.CAR, false, false);
        assertTrue(result.ticket().isPassApplied());

        CheckOutReceipt receipt = parkingService.checkOut(
                "op1", 2L, result.ticket().getTicketCode(), PaymentMethod.UPI, null
        );
        assertEquals(new BigDecimal("0.00"), receipt.payment().getTotalAmount());
    }

    @Test
    void checkOutShouldChargeExactPreviewedExitTimeAndTotal() throws ValidationException, SpotOperationException {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.OCCUPIED, null);
        LocalDateTime mondayEntry = LocalDateTime.of(2026, 12, 21, 10, 0, 0);
        LocalDateTime quotedExitTime = LocalDateTime.of(2026, 12, 21, 11, 59, 40);

        ParkingTicket activeTicket = new ParkingTicket(
                10L,
                "TKT-20261221-0001",
                1L,
                "KA01PV1234",
                VehicleType.CAR,
                1L,
                "F1-C01",
                SpotType.COMPACT,
                1,
                RateType.COMPACT,
                new BigDecimal("1.00"),
                false,
                mondayEntry,
                null,
                TicketStatus.ACTIVE,
                2L
        );
        ticketRepository.ticketsById.put(10L, activeTicket);
        segmentRepository.segments.add(
                new TicketSpotSegment(1L, 10L, 1L, RateType.COMPACT, mondayEntry, null)
        );
        tariffRepository.settings.put("weekend_flat_enabled", "false");

        CheckOutReceipt receipt = parkingService.checkOut(
                "op1", 2L, "TKT-20261221-0001", PaymentMethod.CASH, null, quotedExitTime
        );

        assertEquals(quotedExitTime, receipt.bill().exitTime());
        assertEquals(new BigDecimal("40.00"), receipt.bill().totalAmount());
        assertEquals(new BigDecimal("40.00"), receipt.payment().getTotalAmount());
        assertEquals(quotedExitTime, receipt.payment().getPaidAt());
        assertEquals(SpotStatus.AVAILABLE, spotRepository.spotsById.get(1L).getStatus());
        assertFalse(ticketRepository.findActiveByPlate("KA01PV1234").isPresent());
    }

    @Test
    void relocatedEvTicketShouldPreservePriorEvBaySegmentChargesInBill()
            throws ValidationException, SpotOperationException {
        spotRepository.addSpot(1L, 1, "F1-EV01", SpotType.EV_CHARGING, SpotStatus.AVAILABLE, new BigDecimal("7.0"));
        spotRepository.addSpot(2L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.OCCUPIED, null);

        LocalDateTime entryTime = LocalDateTime.of(2026, 12, 21, 10, 0, 0);
        LocalDateTime relocationTime = LocalDateTime.of(2026, 12, 21, 13, 0, 0);
        LocalDateTime exitTime = LocalDateTime.of(2026, 12, 21, 13, 10, 0);

        ParkingTicket relocatedTicket = new ParkingTicket(
                20L,
                "TKT-20261221-0020",
                1L,
                "KA01EV2020",
                VehicleType.EV_CAR,
                2L,
                "F1-C01",
                SpotType.COMPACT,
                1,
                RateType.COMPACT,
                new BigDecimal("1.00"),
                false,
                entryTime,
                null,
                TicketStatus.ACTIVE,
                2L
        );
        ticketRepository.ticketsById.put(20L, relocatedTicket);
        segmentRepository.segments.add(
                new TicketSpotSegment(1L, 20L, 1L, RateType.EV_BAY, entryTime, relocationTime)
        );
        segmentRepository.segments.add(
                new TicketSpotSegment(2L, 20L, 2L, RateType.COMPACT, relocationTime, null)
        );
        tariffRepository.settings.put("weekend_flat_enabled", "false");

        CheckOutReceipt receipt = parkingService.checkOut(
                "op1", 2L, "TKT-20261221-0020", PaymentMethod.CARD, null, exitTime
        );

        assertEquals(new BigDecimal("95.00"), receipt.bill().parkingFee());
        assertEquals(new BigDecimal("95.00"), receipt.payment().getTotalAmount());
    }

    @Test
    void relocatedStayShouldChargeOneBaseFee() throws ValidationException, SpotOperationException {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        spotRepository.addSpot(2L, 1, "F1-EV01", SpotType.EV_CHARGING, SpotStatus.OCCUPIED, new BigDecimal("7.0"));

        LocalDateTime entryTime = LocalDateTime.of(2026, 12, 21, 10, 0, 0);
        LocalDateTime promotionTime = LocalDateTime.of(2026, 12, 21, 10, 20, 0);
        LocalDateTime exitTime = LocalDateTime.of(2026, 12, 21, 11, 0, 0);

        ParkingTicket promotedTicket = new ParkingTicket(
                21L,
                "TKT-20261221-0021",
                1L,
                "KA01EV2021",
                VehicleType.EV_CAR,
                2L,
                "F1-EV01",
                SpotType.EV_CHARGING,
                1,
                RateType.EV_BAY,
                new BigDecimal("1.00"),
                false,
                entryTime,
                null,
                TicketStatus.ACTIVE,
                2L
        );
        ticketRepository.ticketsById.put(21L, promotedTicket);
        segmentRepository.segments.add(
                new TicketSpotSegment(1L, 21L, 1L, RateType.COMPACT, entryTime, promotionTime)
        );
        segmentRepository.segments.add(
                new TicketSpotSegment(2L, 21L, 2L, RateType.EV_BAY, promotionTime, null)
        );
        tariffRepository.settings.put("weekend_flat_enabled", "false");

        CheckOutReceipt receipt = parkingService.checkOut(
                "op1", 2L, "TKT-20261221-0021", PaymentMethod.CASH, null, exitTime
        );

        assertEquals(1L, receipt.bill().billableHours());
        assertEquals(new BigDecimal("40.00"), receipt.bill().parkingFee());
        assertEquals(new BigDecimal("40.00"), receipt.payment().getTotalAmount());
    }

    @Test
    void stagingThenEvBayOverTwoHoursShouldBillExtraHoursAtEvRate()
            throws ValidationException, SpotOperationException {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        spotRepository.addSpot(2L, 1, "F1-EV01", SpotType.EV_CHARGING, SpotStatus.OCCUPIED, new BigDecimal("7.0"));

        LocalDateTime entryTime = LocalDateTime.of(2026, 12, 21, 10, 0, 0);
        LocalDateTime promotionTime = LocalDateTime.of(2026, 12, 21, 10, 20, 0);
        LocalDateTime exitTime = LocalDateTime.of(2026, 12, 21, 13, 0, 0);

        ParkingTicket promotedTicket = new ParkingTicket(
                22L,
                "TKT-20261221-0022",
                1L,
                "KA01EV2022",
                VehicleType.EV_CAR,
                2L,
                "F1-EV01",
                SpotType.EV_CHARGING,
                1,
                RateType.EV_BAY,
                new BigDecimal("1.00"),
                false,
                entryTime,
                null,
                TicketStatus.ACTIVE,
                2L
        );
        ticketRepository.ticketsById.put(22L, promotedTicket);
        segmentRepository.segments.add(
                new TicketSpotSegment(1L, 22L, 1L, RateType.COMPACT, entryTime, promotionTime)
        );
        segmentRepository.segments.add(
                new TicketSpotSegment(2L, 22L, 2L, RateType.EV_BAY, promotionTime, null)
        );
        tariffRepository.settings.put("weekend_flat_enabled", "false");

        CheckOutReceipt receipt = parkingService.checkOut(
                "op1", 2L, "TKT-20261221-0022", PaymentMethod.CARD, null, exitTime
        );

        assertEquals(3L, receipt.bill().billableHours());
        assertEquals(new BigDecimal("65.00"), receipt.bill().parkingFee());
        assertEquals(new BigDecimal("65.00"), receipt.payment().getTotalAmount());
    }

    @Test
    void checkOutShouldRejectManualFinalKwhExceedingChargerCapacity() {
        spotRepository.addSpot(1L, 1, "F1-EV01", SpotType.EV_CHARGING, SpotStatus.OCCUPIED, new BigDecimal("7.0"));
        LocalDateTime entryTime = LocalDateTime.of(2026, 12, 21, 10, 0, 0);
        LocalDateTime quotedExitTime = LocalDateTime.of(2026, 12, 21, 12, 0, 0);

        ParkingTicket activeTicket = new ParkingTicket(
                30L,
                "TKT-20261221-0030",
                1L,
                "KA01EV3030",
                VehicleType.EV_CAR,
                1L,
                "F1-EV01",
                SpotType.EV_CHARGING,
                1,
                RateType.EV_BAY,
                new BigDecimal("1.00"),
                false,
                entryTime,
                null,
                TicketStatus.ACTIVE,
                2L
        );
        ticketRepository.ticketsById.put(30L, activeTicket);
        chargingSessionRepository.sessions.add(new ChargingSession(
                1L, 30L, 1L, "F1-EV01", new BigDecimal("7.0"), new BigDecimal("12.00"),
                entryTime, null, BigDecimal.ZERO, BigDecimal.ZERO, 0, BigDecimal.ZERO, ChargingStatus.CHARGING
        ));

        ValidationException exception = assertThrows(
                ValidationException.class,
                () -> parkingService.checkOut(
                        "op1", 2L, "TKT-20261221-0030", PaymentMethod.UPI,
                        new BigDecimal("2500.00"), quotedExitTime
                )
        );
        assertTrue(exception.getMessage().contains("exceeds maximum deliverable"));
    }

    @Test
    void tariffUpdateAfterCheckInShouldKeepEntryRatesForParkedVehicles()
            throws ValidationException, SpotOperationException, EvBaysBusyException {
        spotRepository.addSpot(1L, 1, "F1-C01", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        spotRepository.addSpot(2L, 1, "F1-C02", SpotType.COMPACT, SpotStatus.AVAILABLE, null);
        tariffRepository.settings.put("weekend_flat_enabled", "false");

        CheckInResult parkedBeforeUpdate = parkingService.checkIn(
                "op1", 2L, "KA01LK0001", VehicleType.CAR, false, false
        );

        tariffRepository.tariffsByRate.put(RateType.COMPACT, new TariffConfig(
                1L, RateType.COMPACT,
                new BigDecimal("60.00"), new BigDecimal("30.00"),
                new BigDecimal("180.00"), BigDecimal.ZERO, 15, BigDecimal.ZERO
        ));

        CheckInResult parkedAfterUpdate = parkingService.checkIn(
                "op1", 2L, "KA01NW0002", VehicleType.CAR, false, false
        );

        LocalDateTime exitAfterThreeHoursForFirst = parkedBeforeUpdate.ticket().getEntryTime().plusHours(3);
        LocalDateTime exitAfterThreeHoursForSecond = parkedAfterUpdate.ticket().getEntryTime().plusHours(3);

        CheckOutReceipt firstReceipt = parkingService.checkOut(
                "op1", 2L, parkedBeforeUpdate.ticket().getTicketCode(),
                PaymentMethod.CASH, null, exitAfterThreeHoursForFirst
        );
        CheckOutReceipt secondReceipt = parkingService.checkOut(
                "op1", 2L, parkedAfterUpdate.ticket().getTicketCode(),
                PaymentMethod.CASH, null, exitAfterThreeHoursForSecond
        );

        assertEquals(new BigDecimal("60.00"), firstReceipt.bill().parkingFee());
        assertEquals(new BigDecimal("90.00"), secondReceipt.bill().parkingFee());
    }

    @Test
    void checkOutShouldRejectUnknownTicket() {
        SpotOperationException exception = assertThrows(
                SpotOperationException.class,
                () -> parkingService.checkOut("op1", 2L, "UNKNOWN-TKT", PaymentMethod.CARD, null)
        );
        assertTrue(exception.getMessage().contains("No active ticket found"));
    }

    private static final class RollbackAwareTransactionRunner implements TransactionRunner {

        private final InMemoryParkingSpotRepository spotRepository;

        private RollbackAwareTransactionRunner(InMemoryParkingSpotRepository spotRepository) {
            this.spotRepository = spotRepository;
        }

        @Override
        public <R, E extends Exception> R inTransaction(TransactionCallback<R, E> callback) throws E {
            Map<Long, SpotStatus> snapshotStatuses = spotRepository.captureStatuses();
            try {
                return callback.execute(null);
            } catch (SQLException sqlException) {
                spotRepository.restoreStatuses(snapshotStatuses);
                throw new DatabaseException("Test transaction failed", sqlException);
            } catch (RuntimeException runtimeException) {
                spotRepository.restoreStatuses(snapshotStatuses);
                throw runtimeException;
            } catch (Exception checkedException) {
                spotRepository.restoreStatuses(snapshotStatuses);
                throw checkedException;
            }
        }
    }

    private static final class InMemoryVehicleRepository implements VehicleRepository {

        private final Map<String, Vehicle> vehiclesByPlate = new LinkedHashMap<>();
        private long sequence = 1L;

        @Override
        public Vehicle findOrCreate(
                Connection connection,
                String licensePlate,
                VehicleType vehicleType,
                boolean chargingRequested
        ) {
            Vehicle existingVehicle = vehiclesByPlate.get(licensePlate);
            if (existingVehicle != null) {
                return VehicleFactory.create(
                        existingVehicle.getId(),
                        existingVehicle.getLicensePlate(),
                        existingVehicle.getType(),
                        chargingRequested
                );
            }
            Vehicle createdVehicle = VehicleFactory.create(sequence++, licensePlate, vehicleType, chargingRequested);
            vehiclesByPlate.put(licensePlate, createdVehicle);
            return createdVehicle;
        }
    }

    private static final class InMemoryParkingSpotRepository implements ParkingSpotRepository {

        private final Map<Long, ParkingSpot> spotsById = new LinkedHashMap<>();
        private Long statusOverrideOnLockId;
        private SpotStatus statusOverrideOnLock;

        private void addSpot(
                long id,
                int floorNumber,
                String spotCode,
                SpotType spotType,
                SpotStatus status,
                BigDecimal chargerKw
        ) {
            spotsById.put(
                    id,
                    ParkingSpotFactory.create(id, 1L, floorNumber, spotCode, spotType, status, chargerKw)
            );
        }

        private Map<Long, SpotStatus> captureStatuses() {
            Map<Long, SpotStatus> snapshot = new LinkedHashMap<>();
            for (ParkingSpot spot : spotsById.values()) {
                snapshot.put(spot.getId(), spot.getStatus());
            }
            return snapshot;
        }

        private void restoreStatuses(Map<Long, SpotStatus> snapshot) {
            for (Map.Entry<Long, SpotStatus> entry : snapshot.entrySet()) {
                ParkingSpot spot = spotsById.get(entry.getKey());
                if (spot != null) {
                    spot.setStatus(entry.getValue());
                }
            }
        }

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
            ParkingSpot spot = spotsById.get(spotId);
            if (spot != null && statusOverrideOnLockId != null && statusOverrideOnLockId.equals(spotId)) {
                spot.setStatus(statusOverrideOnLock);
            }
            return Optional.ofNullable(spot);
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
            throw new UnsupportedOperationException("Not used in ParkingServiceTest");
        }

        @Override
        public void updateStatus(Connection connection, long spotId, SpotStatus newStatus) {
            ParkingSpot spot = spotsById.get(spotId);
            if (spot != null) {
                spot.setStatus(newStatus);
            }
        }
    }

    private static final class InMemoryParkingTicketRepository implements ParkingTicketRepository {

        private final InMemoryParkingSpotRepository spotRepository;
        private final Map<Long, ParkingTicket> ticketsById = new LinkedHashMap<>();
        private long sequence = 1L;
        private boolean failOnSave;

        private InMemoryParkingTicketRepository(InMemoryParkingSpotRepository spotRepository) {
            this.spotRepository = spotRepository;
        }

        @Override
        public Optional<ParkingTicket> findActiveByPlate(String licensePlate) {
            return ticketsById.values().stream()
                    .filter(ticket -> ticket.getStatus() == TicketStatus.ACTIVE
                            && ticket.getLicensePlate().equals(licensePlate))
                    .findFirst();
        }

        @Override
        public Optional<ParkingTicket> findActiveByPlate(Connection connection, String licensePlate) {
            return findActiveByPlate(licensePlate);
        }

        @Override
        public Optional<ParkingTicket> findActiveByCodeOrPlate(String ticketCodeOrPlate) {
            return ticketsById.values().stream()
                    .filter(ticket -> ticket.getStatus() == TicketStatus.ACTIVE
                            && (ticket.getTicketCode().equals(ticketCodeOrPlate)
                            || ticket.getLicensePlate().equals(ticketCodeOrPlate)))
                    .findFirst();
        }

        @Override
        public Optional<ParkingTicket> findActiveByCodeOrPlateForUpdate(
                Connection connection,
                String ticketCodeOrPlate
        ) {
            return findActiveByCodeOrPlate(ticketCodeOrPlate);
        }

        @Override
        public List<ParkingTicket> findAllActive() {
            return ticketsById.values().stream()
                    .filter(ticket -> ticket.getStatus() == TicketStatus.ACTIVE)
                    .toList();
        }

        @Override
        public String generateNextTicketCode(Connection connection, LocalDate entryDate) {
            return String.format("TKT-%s-%04d", entryDate.toString().replace("-", ""), sequence);
        }

        @Override
        public ParkingTicket save(Connection connection, ParkingTicket ticketDraft) {
            if (failOnSave) {
                throw new DatabaseException("Simulated DB failure saving ticket", null);
            }
            long id = sequence++;
            ParkingTicket savedTicket = new ParkingTicket(
                    id,
                    ticketDraft.getTicketCode(),
                    ticketDraft.getVehicleId(),
                    ticketDraft.getLicensePlate(),
                    ticketDraft.getVehicleType(),
                    ticketDraft.getSpotId(),
                    ticketDraft.getSpotCode(),
                    ticketDraft.getSpotType(),
                    ticketDraft.getFloorNumber(),
                    ticketDraft.getBilledRateType(),
                    ticketDraft.getSurgeMultiplier(),
                    ticketDraft.isPassApplied(),
                    ticketDraft.getEntryTime(),
                    null,
                    TicketStatus.ACTIVE,
                    ticketDraft.getCreatedByUserId()
            );
            ticketsById.put(id, savedTicket);
            return savedTicket;
        }

        @Override
        public void markCompleted(Connection connection, long ticketId, LocalDateTime exitTime) {
            ParkingTicket existingTicket = ticketsById.get(ticketId);
            if (existingTicket != null) {
                ticketsById.put(ticketId, new ParkingTicket(
                        existingTicket.getId(),
                        existingTicket.getTicketCode(),
                        existingTicket.getVehicleId(),
                        existingTicket.getLicensePlate(),
                        existingTicket.getVehicleType(),
                        existingTicket.getSpotId(),
                        existingTicket.getSpotCode(),
                        existingTicket.getSpotType(),
                        existingTicket.getFloorNumber(),
                        existingTicket.getBilledRateType(),
                        existingTicket.getSurgeMultiplier(),
                        existingTicket.isPassApplied(),
                        existingTicket.getEntryTime(),
                        exitTime,
                        TicketStatus.COMPLETED,
                        existingTicket.getCreatedByUserId()
                ));
            }
        }

        @Override
        public void updateSpotAndRate(Connection connection, long ticketId, long newSpotId, RateType newRateType) {
            ParkingTicket existingTicket = ticketsById.get(ticketId);
            ParkingSpot newSpot = spotRepository.spotsById.get(newSpotId);
            if (existingTicket != null && newSpot != null) {
                ticketsById.put(ticketId, new ParkingTicket(
                        existingTicket.getId(),
                        existingTicket.getTicketCode(),
                        existingTicket.getVehicleId(),
                        existingTicket.getLicensePlate(),
                        existingTicket.getVehicleType(),
                        newSpot.getId(),
                        newSpot.getSpotCode(),
                        newSpot.getSpotType(),
                        newSpot.getFloorNumber(),
                        newRateType,
                        existingTicket.getSurgeMultiplier(),
                        existingTicket.isPassApplied(),
                        existingTicket.getEntryTime(),
                        existingTicket.getExitTime(),
                        existingTicket.getStatus(),
                        existingTicket.getCreatedByUserId()
                ));
            }
        }
    }

    private static final class InMemoryTariffRepository implements TariffRepository {

        private final Map<RateType, TariffConfig> tariffsByRate = new EnumMap<>(RateType.class);
        private final Map<String, String> settings = new LinkedHashMap<>();

        private InMemoryTariffRepository() {
            tariffsByRate.put(RateType.COMPACT, new TariffConfig(
                    1L, RateType.COMPACT,
                    new BigDecimal("40.00"), new BigDecimal("20.00"),
                    new BigDecimal("120.00"), BigDecimal.ZERO, 15, BigDecimal.ZERO
            ));
            tariffsByRate.put(RateType.LARGE, new TariffConfig(
                    2L, RateType.LARGE,
                    new BigDecimal("60.00"), new BigDecimal("30.00"),
                    new BigDecimal("180.00"), BigDecimal.ZERO, 15, BigDecimal.ZERO
            ));
            tariffsByRate.put(RateType.BIKE, new TariffConfig(
                    3L, RateType.BIKE,
                    new BigDecimal("20.00"), new BigDecimal("10.00"),
                    new BigDecimal("60.00"), BigDecimal.ZERO, 15, BigDecimal.ZERO
            ));
            tariffsByRate.put(RateType.EV_BAY, new TariffConfig(
                    4L, RateType.EV_BAY,
                    new BigDecimal("50.00"), new BigDecimal("25.00"),
                    new BigDecimal("150.00"), new BigDecimal("12.00"), 15, new BigDecimal("2.00")
            ));
            settings.put("surge_occupancy_threshold_pct", "80");
            settings.put("surge_multiplier", "1.25");
            settings.put("weekend_flat_enabled", "true");
        }

        @Override
        public Optional<TariffConfig> findByRateType(RateType rateType) {
            return Optional.ofNullable(tariffsByRate.get(rateType));
        }

        @Override
        public List<TariffConfig> findAllOrdered() {
            return new ArrayList<>(tariffsByRate.values());
        }

        @Override
        public void updateTariff(Connection connection, TariffConfig updatedTariff) {
            tariffsByRate.put(updatedTariff.getRateType(), updatedTariff);
        }

        @Override
        public Optional<String> getSetting(String settingKey) {
            return Optional.ofNullable(settings.get(settingKey));
        }

        @Override
        public Map<String, String> findAllSettings() {
            return new LinkedHashMap<>(settings);
        }

        @Override
        public void upsertSetting(Connection connection, String settingKey, String settingValue) {
            settings.put(settingKey, settingValue);
        }
    }

    private static final class InMemoryMonthlyPassRepository implements MonthlyPassRepository {

        private final Map<String, MonthlyPass> passesByPlate = new LinkedHashMap<>();

        @Override
        public Optional<MonthlyPass> findActiveByPlate(String licensePlate, LocalDate targetDate) {
            MonthlyPass pass = passesByPlate.get(licensePlate);
            if (pass != null && pass.isValidOn(targetDate)) {
                return Optional.of(pass);
            }
            return Optional.empty();
        }

        @Override
        public List<MonthlyPass> findAllOrdered() {
            return new ArrayList<>(passesByPlate.values());
        }

        @Override
        public List<MonthlyPass> findActiveByPlateForUpdate(Connection connection, String licensePlate) {
            MonthlyPass pass = passesByPlate.get(licensePlate);
            if (pass != null && pass.isActive()) {
                return List.of(pass);
            }
            return List.of();
        }

        @Override
        public MonthlyPass upsertPass(
                Connection connection,
                String licensePlate,
                String holderName,
                LocalDate validFrom,
                LocalDate validUntil
        ) {
            MonthlyPass pass = new MonthlyPass(
                    passesByPlate.size() + 1L, licensePlate, holderName, validFrom, validUntil, true
            );
            passesByPlate.put(licensePlate, pass);
            return pass;
        }

        @Override
        public boolean deactivateByPlate(Connection connection, String licensePlate) {
            MonthlyPass existingPass = passesByPlate.get(licensePlate);
            if (existingPass == null || !existingPass.isActive()) {
                return false;
            }
            passesByPlate.put(licensePlate, new MonthlyPass(
                    existingPass.getId(),
                    existingPass.getLicensePlate(),
                    existingPass.getHolderName(),
                    existingPass.getValidFrom(),
                    existingPass.getValidUntil(),
                    false
            ));
            return true;
        }
    }

    private static final class InMemoryPaymentRepository implements PaymentRepository {

        private final List<Payment> payments = new ArrayList<>();
        private long sequence = 1L;

        @Override
        public Payment save(Connection connection, Payment payment) {
            Payment savedPayment = new Payment(
                    sequence++,
                    payment.getTicketId(),
                    payment.getParkingFee(),
                    payment.getChargingFee(),
                    payment.getIdleFee(),
                    payment.getTotalAmount(),
                    payment.getPaymentMethod(),
                    payment.getPaidAt(),
                    payment.getCollectedByUserId()
            );
            payments.add(savedPayment);
            return savedPayment;
        }
    }

    private static final class InMemoryChargingSessionRepository implements ChargingSessionRepository {

        private final List<ChargingSession> sessions = new ArrayList<>();
        private long sequence = 1L;

        @Override
        public List<ChargingSession> findByTicketId(long ticketId) {
            return sessions.stream()
                    .filter(session -> session.getTicketId() == ticketId)
                    .toList();
        }

        @Override
        public List<ChargingSession> findByTicketIdForUpdate(Connection connection, long ticketId) {
            return new ArrayList<>(findByTicketId(ticketId));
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
                    sequence++,
                    sessionDraft.getTicketId(),
                    sessionDraft.getSpotId(),
                    sessionDraft.getSpotCode(),
                    sessionDraft.getChargerKw(),
                    sessionDraft.getRatePerKwh(),
                    sessionDraft.getStartTime(),
                    sessionDraft.getEndTime(),
                    sessionDraft.getKwhConsumed(),
                    sessionDraft.getEnergyFee(),
                    sessionDraft.getIdleMinutesBilled(),
                    sessionDraft.getIdleFee(),
                    sessionDraft.getStatus()
            );
            sessions.add(savedSession);
            return savedSession;
        }

        @Override
        public void stopSession(
                Connection connection,
                long sessionId,
                LocalDateTime endTime,
                BigDecimal kwhConsumed,
                BigDecimal energyFee
        ) {
            for (int index = 0; index < sessions.size(); index++) {
                ChargingSession session = sessions.get(index);
                if (session.getId() == sessionId) {
                    sessions.set(index, new ChargingSession(
                            session.getId(),
                            session.getTicketId(),
                            session.getSpotId(),
                            session.getSpotCode(),
                            session.getChargerKw(),
                            session.getRatePerKwh(),
                            session.getStartTime(),
                            endTime,
                            kwhConsumed,
                            energyFee,
                            session.getIdleMinutesBilled(),
                            session.getIdleFee(),
                            ChargingStatus.STOPPED
                    ));
                    return;
                }
            }
        }

        @Override
        public void updateIdleCharges(
                Connection connection,
                long sessionId,
                int idleMinutesBilled,
                BigDecimal idleFee
        ) {
            for (int index = 0; index < sessions.size(); index++) {
                ChargingSession session = sessions.get(index);
                if (session.getId() == sessionId) {
                    sessions.set(index, new ChargingSession(
                            session.getId(),
                            session.getTicketId(),
                            session.getSpotId(),
                            session.getSpotCode(),
                            session.getChargerKw(),
                            session.getRatePerKwh(),
                            session.getStartTime(),
                            session.getEndTime(),
                            session.getKwhConsumed(),
                            session.getEnergyFee(),
                            idleMinutesBilled,
                            idleFee,
                            session.getStatus()
                    ));
                    return;
                }
            }
        }
    }

    private static final class InMemoryEvWaitlistRepository implements EvWaitlistRepository {

        private final List<EvWaitlistEntry> entries = new ArrayList<>();
        private long sequence = 1L;

        @Override
        public List<EvWaitlistEntry> findAllWaitingOrdered() {
            return entries.stream()
                    .filter(entry -> entry.getStatus() == WaitlistStatus.WAITING)
                    .toList();
        }

        @Override
        public Optional<EvWaitlistEntry> findHeadWaitingForUpdate(Connection connection) {
            return entries.stream()
                    .filter(entry -> entry.getStatus() == WaitlistStatus.WAITING)
                    .findFirst();
        }

        @Override
        public Optional<EvWaitlistEntry> findWaitingByTicketIdForUpdate(Connection connection, long ticketId) {
            return entries.stream()
                    .filter(entry -> entry.getTicketId() == ticketId && entry.getStatus() == WaitlistStatus.WAITING)
                    .findFirst();
        }

        @Override
        public int countWaiting(Connection connection) {
            return findAllWaitingOrdered().size();
        }

        @Override
        public EvWaitlistEntry save(
                Connection connection,
                long ticketId,
                String ticketCode,
                String licensePlate,
                long currentSpotId,
                String currentSpotCode,
                LocalDateTime queuedAt
        ) {
            EvWaitlistEntry entry = new EvWaitlistEntry(
                    sequence++,
                    ticketId,
                    ticketCode,
                    licensePlate,
                    currentSpotId,
                    currentSpotCode,
                    queuedAt,
                    null,
                    WaitlistStatus.WAITING
            );
            entries.add(entry);
            return entry;
        }

        @Override
        public void markPromoted(Connection connection, long waitlistId, LocalDateTime promotedAt) {
            for (int index = 0; index < entries.size(); index++) {
                EvWaitlistEntry entry = entries.get(index);
                if (entry.getId() == waitlistId) {
                    entries.set(index, new EvWaitlistEntry(
                            entry.getId(),
                            entry.getTicketId(),
                            entry.getTicketCode(),
                            entry.getLicensePlate(),
                            entry.getCurrentSpotId(),
                            entry.getCurrentSpotCode(),
                            entry.getQueuedAt(),
                            promotedAt,
                            WaitlistStatus.PROMOTED
                    ));
                    return;
                }
            }
        }

        @Override
        public void markCancelledByTicketId(Connection connection, long ticketId) {
            for (int index = 0; index < entries.size(); index++) {
                EvWaitlistEntry entry = entries.get(index);
                if (entry.getTicketId() == ticketId && entry.getStatus() == WaitlistStatus.WAITING) {
                    entries.set(index, new EvWaitlistEntry(
                            entry.getId(),
                            entry.getTicketId(),
                            entry.getTicketCode(),
                            entry.getLicensePlate(),
                            entry.getCurrentSpotId(),
                            entry.getCurrentSpotCode(),
                            entry.getQueuedAt(),
                            entry.getPromotedAt(),
                            WaitlistStatus.CANCELLED
                    ));
                }
            }
        }
    }

    private static final class InMemoryTicketSegmentRepository implements TicketSegmentRepository {

        private final List<TicketSpotSegment> segments = new ArrayList<>();
        private long sequence = 1L;

        @Override
        public List<TicketSpotSegment> findByTicketId(long ticketId) {
            return segments.stream()
                    .filter(segment -> segment.ticketId() == ticketId)
                    .toList();
        }

        @Override
        public List<TicketSpotSegment> findByTicketIdForUpdate(Connection connection, long ticketId) {
            return new ArrayList<>(findByTicketId(ticketId));
        }

        @Override
        public TicketSpotSegment openSegment(
                Connection connection,
                long ticketId,
                long spotId,
                TariffConfig tariffSnapshot,
                LocalDateTime startTime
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
