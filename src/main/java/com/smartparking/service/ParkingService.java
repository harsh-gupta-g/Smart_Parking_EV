package com.smartparking.service;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.EvBaysBusyException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.BillBreakdown;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.CheckInResult;
import com.smartparking.model.CheckOutReceipt;
import com.smartparking.model.EvWaitlistEntry;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.Payment;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleFactory;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.PaymentMethod;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.TicketStatus;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.EvWaitlistRepository;
import com.smartparking.repository.MonthlyPassRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.PaymentRepository;
import com.smartparking.repository.TariffRepository;
import com.smartparking.repository.VehicleRepository;
import com.smartparking.strategy.allocation.SpotAllocationStrategy;
import com.smartparking.strategy.pricing.EvBillingCalculator;
import com.smartparking.strategy.pricing.PricingStrategy;
import com.smartparking.strategy.pricing.PricingStrategyFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class ParkingService {

    private static final int DEFAULT_SURGE_THRESHOLD_PERCENT = 80;
    private static final BigDecimal DEFAULT_SURGE_MULTIPLIER = new BigDecimal("1.25");
    private static final Comparator<ParkingSpot> SPOT_ALLOCATION_ORDER =
            Comparator.comparingInt(ParkingSpot::getFloorNumber)
                    .thenComparing(ParkingSpot::getSpotCode);

    private final VehicleRepository vehicleRepository;
    private final ParkingSpotRepository spotRepository;
    private final ParkingTicketRepository ticketRepository;
    private final TariffRepository tariffRepository;
    private final MonthlyPassRepository monthlyPassRepository;
    private final PaymentRepository paymentRepository;
    private final ChargingSessionRepository chargingSessionRepository;
    private final EvWaitlistRepository waitlistRepository;
    private final AuditLogRepository auditLogRepository;
    private final ChargingService chargingService;
    private final SpotAllocationStrategy allocationStrategy;

    public ParkingService(
            VehicleRepository vehicleRepository,
            ParkingSpotRepository spotRepository,
            ParkingTicketRepository ticketRepository,
            TariffRepository tariffRepository,
            MonthlyPassRepository monthlyPassRepository,
            PaymentRepository paymentRepository,
            ChargingSessionRepository chargingSessionRepository,
            EvWaitlistRepository waitlistRepository,
            AuditLogRepository auditLogRepository,
            ChargingService chargingService,
            SpotAllocationStrategy allocationStrategy
    ) {
        this.vehicleRepository = Objects.requireNonNull(vehicleRepository);
        this.spotRepository = Objects.requireNonNull(spotRepository);
        this.ticketRepository = Objects.requireNonNull(ticketRepository);
        this.tariffRepository = Objects.requireNonNull(tariffRepository);
        this.monthlyPassRepository = Objects.requireNonNull(monthlyPassRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.chargingSessionRepository = Objects.requireNonNull(chargingSessionRepository);
        this.waitlistRepository = Objects.requireNonNull(waitlistRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.chargingService = Objects.requireNonNull(chargingService);
        this.allocationStrategy = Objects.requireNonNull(allocationStrategy);
    }

    public CheckInResult checkIn(
            String actorUsername,
            long actorUserId,
            String rawLicensePlate,
            VehicleType vehicleType,
            boolean chargingRequested,
            boolean acceptStagingWaitlist
    ) throws ValidationException, SpotOperationException, EvBaysBusyException {
        String normalizedPlate = normalizeLicensePlate(rawLicensePlate);

        Optional<ParkingTicket> existingTicket = ticketRepository.findActiveByPlate(normalizedPlate);
        if (existingTicket.isPresent()) {
            throw new SpotOperationException(
                    "Vehicle " + normalizedPlate
                            + " already has an ACTIVE ticket: "
                            + existingTicket.get().getTicketCode()
            );
        }

        boolean hasMonthlyPass = monthlyPassRepository.findActiveByPlate(normalizedPlate, LocalDate.now()).isPresent();

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                List<ParkingSpot> allSpots = spotRepository.findAllOrdered(connection);
                Vehicle candidateVehicle = VehicleFactory.create(0L, normalizedPlate, vehicleType, chargingRequested);
                Optional<ParkingSpot> directMatch = allocationStrategy.findBestSpot(allSpots, candidateVehicle);

                boolean enrollInWaitlist = false;
                ParkingSpot chosenSpot;
                if (directMatch.isPresent()) {
                    chosenSpot = directMatch.get();
                } else if (vehicleType == VehicleType.EV_CAR && chargingRequested) {
                    ParkingSpot stagingCandidate = findBestStagingSpot(allSpots)
                            .orElseThrow(() -> new SpotOperationException(
                                    "Facility full: all EV charging bays and standard staging spots are occupied."
                            ));
                    if (!acceptStagingWaitlist) {
                        connection.rollback();
                        throw new EvBaysBusyException(stagingCandidate);
                    }
                    chosenSpot = stagingCandidate;
                    enrollInWaitlist = true;
                } else {
                    throw new SpotOperationException(
                            "Facility full: no compatible AVAILABLE spot found for " + vehicleType + "."
                    );
                }

                ParkingSpot lockedSpot = spotRepository.findByIdForUpdate(connection, chosenSpot.getId())
                        .orElseThrow(() -> new SpotOperationException("Allocated spot no longer exists."));
                if (lockedSpot.getStatus() != SpotStatus.AVAILABLE) {
                    throw new SpotOperationException(
                            "Spot " + lockedSpot.getSpotCode() + " was just occupied by another gate. Please retry."
                    );
                }

                Vehicle persistedVehicle = vehicleRepository.findOrCreate(
                        connection, normalizedPlate, vehicleType, chargingRequested
                );
                RateType billedRateType = enrollInWaitlist
                        ? RateType.COMPACT
                        : allocationStrategy.resolveBilledRateType(persistedVehicle, lockedSpot, false);
                boolean overflowRateProtected = billedRateType != lockedSpot.getDefaultRateType();
                BigDecimal surgeMultiplier = resolveSurgeMultiplier(allSpots);

                spotRepository.updateStatus(connection, lockedSpot.getId(), SpotStatus.OCCUPIED);

                LocalDateTime entryTime = LocalDateTime.now();
                String ticketCode = ticketRepository.generateNextTicketCode(connection, entryTime.toLocalDate());
                ParkingTicket ticketDraft = new ParkingTicket(
                        0L,
                        ticketCode,
                        persistedVehicle.getId(),
                        normalizedPlate,
                        vehicleType,
                        lockedSpot.getId(),
                        lockedSpot.getSpotCode(),
                        lockedSpot.getSpotType(),
                        lockedSpot.getFloorNumber(),
                        billedRateType,
                        surgeMultiplier,
                        hasMonthlyPass,
                        entryTime,
                        null,
                        TicketStatus.ACTIVE,
                        actorUserId
                );

                ParkingTicket savedTicket = ticketRepository.save(connection, ticketDraft);

                ChargingSession startedEvSession = null;
                Integer waitlistPosition = null;
                if (enrollInWaitlist) {
                    waitlistRepository.save(
                            connection,
                            savedTicket.getId(),
                            ticketCode,
                            normalizedPlate,
                            lockedSpot.getId(),
                            lockedSpot.getSpotCode(),
                            entryTime
                    );
                    waitlistPosition = waitlistRepository.countWaiting(connection);
                } else if (vehicleType == VehicleType.EV_CAR
                        && chargingRequested
                        && lockedSpot.getSpotType() == SpotType.EV_CHARGING) {
                    TariffConfig evTariffConfig = chargingService.getEvTariff();
                    startedEvSession = chargingService.startSessionInTransaction(
                            connection,
                            savedTicket.getId(),
                            lockedSpot,
                            evTariffConfig,
                            entryTime
                    );
                }

                String auditDetails = String.format(
                        "Plate=%s, Type=%s, Spot=%s, Rate=%s, Surge=%.2fx, Pass=%s, EV=%s, WaitlistPos=%s",
                        normalizedPlate,
                        vehicleType,
                        lockedSpot.getSpotCode(),
                        billedRateType,
                        surgeMultiplier,
                        hasMonthlyPass,
                        startedEvSession != null,
                        waitlistPosition != null ? waitlistPosition : "NONE"
                );
                auditLogRepository.log(
                        connection,
                        actorUsername,
                        enrollInWaitlist ? "CHECK_IN_WAITLIST" : "CHECK_IN",
                        ticketCode,
                        auditDetails
                );

                connection.commit();
                lockedSpot.setStatus(SpotStatus.OCCUPIED);
                return new CheckInResult(
                        savedTicket, lockedSpot, overflowRateProtected, startedEvSession, waitlistPosition
                );
            } catch (EvBaysBusyException | SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed during vehicle check-in", sqlException);
        }
    }

    public BillBreakdown previewBill(String rawTicketCodeOrPlate)
            throws ValidationException, SpotOperationException {
        String lookupKey = normalizeLookupKey(rawTicketCodeOrPlate);
        ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlate(lookupKey)
                .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));
        List<ChargingSession> chargingSessions = chargingSessionRepository.findByTicketId(activeTicket.getId());
        return calculateBill(activeTicket, chargingSessions, LocalDateTime.now(), null);
    }

    public CheckOutReceipt checkOut(
            String actorUsername,
            long actorUserId,
            String rawTicketCodeOrPlate,
            PaymentMethod paymentMethod,
            BigDecimal finalKwhOverride
    ) throws ValidationException, SpotOperationException {
        String lookupKey = normalizeLookupKey(rawTicketCodeOrPlate);
        if (paymentMethod == null) {
            throw new ValidationException("Payment method is required.");
        }
        if (finalKwhOverride != null && finalKwhOverride.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Final kWh reading cannot be negative.");
        }

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(connection, lookupKey)
                        .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));

                ParkingSpot lockedSpot = spotRepository.findByIdForUpdate(connection, activeTicket.getSpotId())
                        .orElseThrow(() -> new SpotOperationException("Assigned spot no longer exists."));

                LocalDateTime exitTime = LocalDateTime.now();
                List<ChargingSession> chargingSessions =
                        chargingSessionRepository.findByTicketIdForUpdate(connection, activeTicket.getId());

                boolean finalizedOpenSession = false;
                for (int index = 0; index < chargingSessions.size(); index++) {
                    ChargingSession session = chargingSessions.get(index);
                    if (session.getStatus() == ChargingStatus.CHARGING) {
                        ChargingSession stoppedSession = chargingService.stopSessionInTransaction(
                                connection, session, finalKwhOverride, exitTime
                        );
                        chargingSessions.set(index, stoppedSession);
                        finalizedOpenSession = true;
                    }
                }

                BillBreakdown billBreakdown = calculateBill(
                        activeTicket, chargingSessions, exitTime, finalKwhOverride
                );

                if (!finalizedOpenSession
                        && activeTicket.getSpotType() == SpotType.EV_CHARGING
                        && !chargingSessions.isEmpty()) {
                    ChargingSession latestSession = chargingSessions.get(chargingSessions.size() - 1);
                    if (latestSession.getSpotId() == activeTicket.getSpotId()
                            && latestSession.getEndTime() != null) {
                        TariffConfig evTariffConfig = chargingService.getEvTariff();
                        long liveIdleMinutes = EvBillingCalculator.calculateBillableIdleMinutes(
                                latestSession.getEndTime(), exitTime, evTariffConfig.getEvGraceMinutes()
                        );
                        BigDecimal liveIdleFee = EvBillingCalculator.calculateIdleFee(
                                liveIdleMinutes, evTariffConfig.getEvIdlePerMin()
                        );
                        if (liveIdleMinutes > 0) {
                            chargingSessionRepository.updateIdleCharges(
                                    connection, latestSession.getId(), (int) liveIdleMinutes, liveIdleFee
                            );
                        }
                    }
                }

                waitlistRepository.markCancelledByTicketId(connection, activeTicket.getId());
                ticketRepository.markCompleted(connection, activeTicket.getId(), exitTime);
                Payment savedPayment = paymentRepository.save(connection, new Payment(
                        0L,
                        activeTicket.getId(),
                        billBreakdown.parkingFee(),
                        billBreakdown.chargingFee(),
                        billBreakdown.idleFee(),
                        billBreakdown.totalAmount(),
                        paymentMethod,
                        exitTime,
                        actorUserId
                ));
                spotRepository.updateStatus(connection, lockedSpot.getId(), SpotStatus.AVAILABLE);

                String waitlistNotification = null;
                if (lockedSpot.getSpotType() == SpotType.EV_CHARGING) {
                    Optional<EvWaitlistEntry> nextQueuedEntry =
                            waitlistRepository.findHeadWaitingForUpdate(connection);
                    if (nextQueuedEntry.isPresent()) {
                        EvWaitlistEntry headEntry = nextQueuedEntry.get();
                        waitlistNotification = String.format(
                                "[Q] EV bay %s is now FREE! Next queued EV: %s (currently at %s).",
                                lockedSpot.getSpotCode(),
                                headEntry.getLicensePlate(),
                                headEntry.getCurrentSpotCode()
                        );
                    }
                }

                String auditDetails = String.format(
                        "Plate=%s, Spot=%s, Parking=%.2f, EV=%.2f, Idle=%.2f, Total=%.2f, Method=%s",
                        activeTicket.getLicensePlate(),
                        lockedSpot.getSpotCode(),
                        billBreakdown.parkingFee(),
                        billBreakdown.chargingFee(),
                        billBreakdown.idleFee(),
                        billBreakdown.totalAmount(),
                        paymentMethod
                );
                auditLogRepository.log(
                        connection, actorUsername, "CHECK_OUT", activeTicket.getTicketCode(), auditDetails
                );

                connection.commit();
                return new CheckOutReceipt(billBreakdown, savedPayment, waitlistNotification);
            } catch (SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed during vehicle check-out", sqlException);
        }
    }

    public List<ParkingTicket> getActiveTickets() {
        return ticketRepository.findAllActive();
    }

    private Optional<ParkingSpot> findBestStagingSpot(List<ParkingSpot> allSpots) {
        return allSpots.stream()
                .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.AVAILABLE)
                .filter(parkingSpot -> parkingSpot.getSpotType() == SpotType.COMPACT)
                .min(SPOT_ALLOCATION_ORDER)
                .or(() -> allSpots.stream()
                        .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.AVAILABLE)
                        .filter(parkingSpot -> parkingSpot.getSpotType() == SpotType.LARGE)
                        .min(SPOT_ALLOCATION_ORDER));
    }

    private BillBreakdown calculateBill(
            ParkingTicket ticket,
            List<ChargingSession> chargingSessions,
            LocalDateTime exitTime,
            BigDecimal finalKwhOverride
    ) {
        TariffConfig parkingTariffConfig = tariffRepository.findByRateType(ticket.getBilledRateType())
                .orElseThrow(() -> new DatabaseException(
                        "Missing tariff config for rate type " + ticket.getBilledRateType(), null
                ));

        boolean weekendFlatEnabled = tariffRepository.getSetting("weekend_flat_enabled")
                .map(Boolean::parseBoolean)
                .orElse(true);

        PricingStrategy pricingStrategy = PricingStrategyFactory.resolve(ticket.getEntryTime(), weekendFlatEnabled);
        long durationMinutes = PricingStrategy.calculateDurationMinutes(ticket.getEntryTime(), exitTime);
        long billableHours = PricingStrategy.calculateBillableHours(durationMinutes);

        BigDecimal parkingFee = pricingStrategy.calculateParkingFee(
                parkingTariffConfig,
                ticket.getEntryTime(),
                exitTime,
                ticket.getSurgeMultiplier(),
                ticket.isPassApplied()
        );

        BigDecimal totalKwhUsed = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal chargingFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        boolean hasOpenChargingSession = false;

        for (ChargingSession session : chargingSessions) {
            if (session.getStatus() == ChargingStatus.CHARGING) {
                hasOpenChargingSession = true;
                BigDecimal sessionKwh = finalKwhOverride != null
                        ? finalKwhOverride.setScale(2, RoundingMode.HALF_UP)
                        : EvBillingCalculator.estimateKwh(
                                session.getStartTime(), exitTime, session.getChargerKw()
                        );
                totalKwhUsed = totalKwhUsed.add(sessionKwh);
                chargingFee = chargingFee.add(
                        EvBillingCalculator.calculateEnergyFee(sessionKwh, session.getRatePerKwh())
                );
            } else {
                totalKwhUsed = totalKwhUsed.add(session.getKwhConsumed());
                chargingFee = chargingFee.add(session.getEnergyFee());
            }
        }

        long idleMinutesBilled = 0L;
        BigDecimal idleFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (int index = 0; index < chargingSessions.size(); index++) {
            ChargingSession session = chargingSessions.get(index);
            boolean isLatestStoppedOnEvBay = !hasOpenChargingSession
                    && index == chargingSessions.size() - 1
                    && ticket.getSpotType() == SpotType.EV_CHARGING
                    && session.getStatus() == ChargingStatus.STOPPED
                    && session.getSpotId() == ticket.getSpotId()
                    && session.getEndTime() != null;

            if (isLatestStoppedOnEvBay) {
                TariffConfig evTariffConfig = chargingService.getEvTariff();
                long liveIdleMinutes = EvBillingCalculator.calculateBillableIdleMinutes(
                        session.getEndTime(), exitTime, evTariffConfig.getEvGraceMinutes()
                );
                idleMinutesBilled += liveIdleMinutes;
                idleFee = idleFee.add(
                        EvBillingCalculator.calculateIdleFee(liveIdleMinutes, evTariffConfig.getEvIdlePerMin())
                );
            } else {
                idleMinutesBilled += session.getIdleMinutesBilled();
                idleFee = idleFee.add(session.getIdleFee());
            }
        }

        BigDecimal totalAmount = parkingFee.add(chargingFee).add(idleFee).setScale(2, RoundingMode.HALF_UP);
        return new BillBreakdown(
                ticket,
                exitTime,
                durationMinutes,
                billableHours,
                pricingStrategy.isWeekendFlat(),
                parkingFee,
                totalKwhUsed.setScale(2, RoundingMode.HALF_UP),
                chargingFee.setScale(2, RoundingMode.HALF_UP),
                idleMinutesBilled,
                idleFee.setScale(2, RoundingMode.HALF_UP),
                hasOpenChargingSession,
                totalAmount
        );
    }

    private BigDecimal resolveSurgeMultiplier(List<ParkingSpot> allSpots) {
        long activeCapacity = allSpots.stream()
                .filter(parkingSpot -> parkingSpot.getStatus() != SpotStatus.MAINTENANCE)
                .count();
        if (activeCapacity == 0) {
            return BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);
        }
        long occupiedCount = allSpots.stream()
                .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.OCCUPIED)
                .count();

        int thresholdPercent = tariffRepository.getSetting("surge_occupancy_threshold_pct")
                .map(this::parseIntegerOrDefault)
                .orElse(DEFAULT_SURGE_THRESHOLD_PERCENT);

        if (occupiedCount * 100L > thresholdPercent * activeCapacity) {
            return tariffRepository.getSetting("surge_multiplier")
                    .map(this::parseDecimalOrDefault)
                    .orElse(DEFAULT_SURGE_MULTIPLIER)
                    .setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);
    }

    private int parseIntegerOrDefault(String rawValue) {
        try {
            return Integer.parseInt(rawValue.trim());
        } catch (NumberFormatException numberFormatException) {
            return DEFAULT_SURGE_THRESHOLD_PERCENT;
        }
    }

    private BigDecimal parseDecimalOrDefault(String rawValue) {
        try {
            return new BigDecimal(rawValue.trim());
        } catch (NumberFormatException numberFormatException) {
            return DEFAULT_SURGE_MULTIPLIER;
        }
    }

    private String normalizeLicensePlate(String rawLicensePlate) throws ValidationException {
        try {
            return Vehicle.normalizePlate(rawLicensePlate);
        } catch (IllegalArgumentException illegalArgumentException) {
            throw new ValidationException(illegalArgumentException.getMessage());
        }
    }

    private String normalizeLookupKey(String rawLookupKey) throws ValidationException {
        if (rawLookupKey == null || rawLookupKey.isBlank()) {
            throw new ValidationException("Ticket code or license plate cannot be blank.");
        }
        return rawLookupKey.trim().toUpperCase().replaceAll("\\s+", "");
    }
}
