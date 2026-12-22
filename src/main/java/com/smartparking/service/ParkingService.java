package com.smartparking.service;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.BillBreakdown;
import com.smartparking.model.CheckInResult;
import com.smartparking.model.CheckOutReceipt;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.Payment;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleFactory;
import com.smartparking.model.enums.PaymentMethod;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.TicketStatus;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.MonthlyPassRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.PaymentRepository;
import com.smartparking.repository.TariffRepository;
import com.smartparking.repository.VehicleRepository;
import com.smartparking.strategy.allocation.SpotAllocationStrategy;
import com.smartparking.strategy.pricing.PricingStrategy;
import com.smartparking.strategy.pricing.PricingStrategyFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class ParkingService {

    private static final int DEFAULT_SURGE_THRESHOLD_PERCENT = 80;
    private static final BigDecimal DEFAULT_SURGE_MULTIPLIER = new BigDecimal("1.25");

    private final VehicleRepository vehicleRepository;
    private final ParkingSpotRepository spotRepository;
    private final ParkingTicketRepository ticketRepository;
    private final TariffRepository tariffRepository;
    private final MonthlyPassRepository monthlyPassRepository;
    private final PaymentRepository paymentRepository;
    private final AuditLogRepository auditLogRepository;
    private final SpotAllocationStrategy allocationStrategy;

    public ParkingService(
            VehicleRepository vehicleRepository,
            ParkingSpotRepository spotRepository,
            ParkingTicketRepository ticketRepository,
            TariffRepository tariffRepository,
            MonthlyPassRepository monthlyPassRepository,
            PaymentRepository paymentRepository,
            AuditLogRepository auditLogRepository,
            SpotAllocationStrategy allocationStrategy
    ) {
        this.vehicleRepository = Objects.requireNonNull(vehicleRepository);
        this.spotRepository = Objects.requireNonNull(spotRepository);
        this.ticketRepository = Objects.requireNonNull(ticketRepository);
        this.tariffRepository = Objects.requireNonNull(tariffRepository);
        this.monthlyPassRepository = Objects.requireNonNull(monthlyPassRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.allocationStrategy = Objects.requireNonNull(allocationStrategy);
    }

    public CheckInResult checkIn(
            String actorUsername,
            long actorUserId,
            String rawLicensePlate,
            VehicleType vehicleType,
            boolean chargingRequested
    ) throws ValidationException, SpotOperationException {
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
                ParkingSpot chosenSpot = allocationStrategy.findBestSpot(allSpots, candidateVehicle)
                        .orElseThrow(() -> new SpotOperationException(
                                buildNoSpotMessage(vehicleType, chargingRequested)
                        ));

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
                RateType billedRateType = allocationStrategy.resolveBilledRateType(
                        persistedVehicle, lockedSpot, false
                );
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
                String auditDetails = String.format(
                        "Plate=%s, Type=%s, Spot=%s, Rate=%s, Surge=%.2fx, Pass=%s",
                        normalizedPlate, vehicleType, lockedSpot.getSpotCode(),
                        billedRateType, surgeMultiplier, hasMonthlyPass
                );
                auditLogRepository.log(connection, actorUsername, "CHECK_IN", ticketCode, auditDetails);

                connection.commit();
                lockedSpot.setStatus(SpotStatus.OCCUPIED);
                return new CheckInResult(savedTicket, lockedSpot, overflowRateProtected);
            } catch (SpotOperationException | RuntimeException exception) {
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
        return calculateBill(activeTicket, LocalDateTime.now());
    }

    public CheckOutReceipt checkOut(
            String actorUsername,
            long actorUserId,
            String rawTicketCodeOrPlate,
            PaymentMethod paymentMethod
    ) throws ValidationException, SpotOperationException {
        String lookupKey = normalizeLookupKey(rawTicketCodeOrPlate);
        if (paymentMethod == null) {
            throw new ValidationException("Payment method is required.");
        }

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(connection, lookupKey)
                        .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));

                ParkingSpot lockedSpot = spotRepository.findByIdForUpdate(connection, activeTicket.getSpotId())
                        .orElseThrow(() -> new SpotOperationException("Assigned spot no longer exists."));

                LocalDateTime exitTime = LocalDateTime.now();
                BillBreakdown billBreakdown = calculateBill(activeTicket, exitTime);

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

                String auditDetails = String.format(
                        "Plate=%s, Spot=%s, Total=%.2f, Method=%s",
                        activeTicket.getLicensePlate(), lockedSpot.getSpotCode(),
                        billBreakdown.totalAmount(), paymentMethod
                );
                auditLogRepository.log(
                        connection, actorUsername, "CHECK_OUT", activeTicket.getTicketCode(), auditDetails
                );

                connection.commit();
                return new CheckOutReceipt(billBreakdown, savedPayment);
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

    private BillBreakdown calculateBill(ParkingTicket ticket, LocalDateTime exitTime) {
        TariffConfig tariffConfig = tariffRepository.findByRateType(ticket.getBilledRateType())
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
                tariffConfig,
                ticket.getEntryTime(),
                exitTime,
                ticket.getSurgeMultiplier(),
                ticket.isPassApplied()
        );
        BigDecimal chargingFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal idleFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalAmount = parkingFee.add(chargingFee).add(idleFee).setScale(2, RoundingMode.HALF_UP);

        return new BillBreakdown(
                ticket,
                exitTime,
                durationMinutes,
                billableHours,
                pricingStrategy.isWeekendFlat(),
                parkingFee,
                chargingFee,
                idleFee,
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

    private String buildNoSpotMessage(VehicleType vehicleType, boolean chargingRequested) {
        if (vehicleType == VehicleType.EV_CAR && chargingRequested) {
            return "All EV charging bays are currently full or under maintenance.";
        }
        return "Facility full: no compatible AVAILABLE spot found for " + vehicleType + ".";
    }
}
