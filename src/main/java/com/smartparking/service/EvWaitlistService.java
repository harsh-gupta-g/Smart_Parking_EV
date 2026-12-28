package com.smartparking.service;

import com.smartparking.config.TransactionRunner;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.EvWaitlistEntry;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.RelocationResult;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleFactory;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.EvWaitlistRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.TariffRepository;
import com.smartparking.repository.TicketSegmentRepository;
import com.smartparking.strategy.allocation.SpotAllocationStrategy;
import com.smartparking.strategy.pricing.EvBillingCalculator;
import com.smartparking.strategy.pricing.EvBillingCalculator.IdleChargeSummary;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

public class EvWaitlistService {

    private final EvWaitlistRepository waitlistRepository;
    private final ParkingTicketRepository ticketRepository;
    private final ParkingSpotRepository spotRepository;
    private final ChargingSessionRepository chargingSessionRepository;
    private final TicketSegmentRepository ticketSegmentRepository;
    private final TariffRepository tariffRepository;
    private final AuditLogRepository auditLogRepository;
    private final ChargingService chargingService;
    private final SpotAllocationStrategy allocationStrategy;
    private final TransactionRunner transactionRunner;

    public EvWaitlistService(
            EvWaitlistRepository waitlistRepository,
            ParkingTicketRepository ticketRepository,
            ParkingSpotRepository spotRepository,
            ChargingSessionRepository chargingSessionRepository,
            TicketSegmentRepository ticketSegmentRepository,
            TariffRepository tariffRepository,
            AuditLogRepository auditLogRepository,
            ChargingService chargingService,
            SpotAllocationStrategy allocationStrategy,
            TransactionRunner transactionRunner
    ) {
        this.waitlistRepository = Objects.requireNonNull(waitlistRepository);
        this.ticketRepository = Objects.requireNonNull(ticketRepository);
        this.spotRepository = Objects.requireNonNull(spotRepository);
        this.chargingSessionRepository = Objects.requireNonNull(chargingSessionRepository);
        this.ticketSegmentRepository = Objects.requireNonNull(ticketSegmentRepository);
        this.tariffRepository = Objects.requireNonNull(tariffRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.chargingService = Objects.requireNonNull(chargingService);
        this.allocationStrategy = Objects.requireNonNull(allocationStrategy);
        this.transactionRunner = Objects.requireNonNull(transactionRunner);
    }

    public List<EvWaitlistEntry> getWaitingQueue() {
        return waitlistRepository.findAllWaitingOrdered();
    }

    public RelocationResult promoteNextWaitlistedToEvBay(String actorUsername)
            throws SpotOperationException {
        TariffConfig evTariffConfig = chargingService.getEvTariff();

        return transactionRunner.inTransaction(connection -> {
            EvWaitlistEntry headEntry = waitlistRepository.findHeadWaitingForUpdate(connection)
                    .orElseThrow(() -> new SpotOperationException("EV waitlist is currently empty."));

            ParkingTicket activeTicket = ticketRepository
                    .findActiveByCodeOrPlateForUpdate(connection, headEntry.getTicketCode())
                    .orElseThrow(() -> new SpotOperationException("Waitlisted ticket is no longer active."));

            ParkingSpot previousStagingSpot = spotRepository.findByIdForUpdate(connection, activeTicket.getSpotId())
                    .orElseThrow(() -> new SpotOperationException("Current staging spot not found."));

            List<ParkingSpot> allSpots = spotRepository.findAllOrdered(connection);
            ParkingSpot evCandidate = allocationStrategy.findBestAvailableEvSpot(allSpots)
                    .orElseThrow(() -> new SpotOperationException(
                            "No EV_CHARGING bay is currently AVAILABLE for promotion."
                    ));

            ParkingSpot lockedEvSpot = spotRepository.findByIdForUpdate(connection, evCandidate.getId())
                    .orElseThrow(() -> new SpotOperationException("Target EV spot no longer exists."));
            if (lockedEvSpot.getStatus() != SpotStatus.AVAILABLE) {
                throw new SpotOperationException(
                        "EV bay " + lockedEvSpot.getSpotCode() + " was just taken. Please retry."
                );
            }

            LocalDateTime relocationTime = LocalDateTime.now();
            spotRepository.updateStatus(connection, previousStagingSpot.getId(), SpotStatus.AVAILABLE);
            spotRepository.updateStatus(connection, lockedEvSpot.getId(), SpotStatus.OCCUPIED);
            ticketSegmentRepository.closeOpenSegments(connection, activeTicket.getId(), relocationTime);
            ticketSegmentRepository.openSegment(
                    connection, activeTicket.getId(), lockedEvSpot.getId(), evTariffConfig, relocationTime
            );
            ticketRepository.updateSpotAndRate(
                    connection, activeTicket.getId(), lockedEvSpot.getId(), RateType.EV_BAY
            );
            waitlistRepository.markPromoted(connection, headEntry.getId(), relocationTime);

            ChargingSession startedSession = chargingService.startSessionInTransaction(
                    connection, activeTicket.getId(), lockedEvSpot, evTariffConfig, relocationTime
            );

            auditLogRepository.log(
                    connection,
                    actorUsername,
                    "RELOCATE_TO_EV",
                    activeTicket.getTicketCode(),
                    String.format(
                            "%s -> %s (Waitlist Promoted)",
                            previousStagingSpot.getSpotCode(),
                            lockedEvSpot.getSpotCode()
                    )
            );

            ParkingTicket updatedTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(
                    connection, activeTicket.getTicketCode()
            ).orElse(activeTicket);
            lockedEvSpot.setStatus(SpotStatus.OCCUPIED);
            return new RelocationResult(
                    updatedTicket,
                    previousStagingSpot.getSpotCode(),
                    lockedEvSpot,
                    startedSession,
                    0L,
                    BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
            );
        });
    }

    public RelocationResult relocateChargedEvToStandardSpot(String actorUsername, String rawTicketCodeOrPlate)
            throws ValidationException, SpotOperationException {
        if (rawTicketCodeOrPlate == null || rawTicketCodeOrPlate.isBlank()) {
            throw new ValidationException("Ticket code or license plate cannot be blank.");
        }
        String lookupKey = rawTicketCodeOrPlate.trim().toUpperCase().replaceAll("\\s+", "");
        TariffConfig evTariffConfig = chargingService.getEvTariff();

        return transactionRunner.inTransaction(connection -> {
            ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(connection, lookupKey)
                    .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));

            ParkingSpot previousEvSpot = spotRepository.findByIdForUpdate(connection, activeTicket.getSpotId())
                    .orElseThrow(() -> new SpotOperationException("Current parking spot not found."));
            if (previousEvSpot.getSpotType() != SpotType.EV_CHARGING) {
                throw new SpotOperationException(
                        "Ticket " + activeTicket.getTicketCode()
                                + " is already on a standard spot (" + previousEvSpot.getSpotCode() + ")."
                );
            }

            if (chargingSessionRepository.findActiveByTicketIdForUpdate(connection, activeTicket.getId()).isPresent()) {
                throw new SpotOperationException(
                        "Charging is still RUNNING on " + previousEvSpot.getSpotCode()
                                + ". Stop charging before relocating to a standard spot."
                );
            }

            List<ParkingSpot> allSpots = spotRepository.findAllOrdered(connection);
            ParkingSpot standardCandidate = allocationStrategy.findBestStandardStagingSpot(allSpots)
                    .orElseThrow(() -> new SpotOperationException(
                            "No free COMPACT or LARGE standard spot is available for relocation."
                    ));

            ParkingSpot lockedStandardSpot = spotRepository.findByIdForUpdate(connection, standardCandidate.getId())
                    .orElseThrow(() -> new SpotOperationException("Target standard spot no longer exists."));
            if (lockedStandardSpot.getStatus() != SpotStatus.AVAILABLE) {
                throw new SpotOperationException(
                        "Standard spot " + lockedStandardSpot.getSpotCode() + " was just occupied. Please retry."
                );
            }

            LocalDateTime relocationTime = LocalDateTime.now();
            List<ChargingSession> chargingSessions =
                    chargingSessionRepository.findByTicketIdForUpdate(connection, activeTicket.getId());
            IdleChargeSummary idleSummary = EvBillingCalculator.evaluateLiveBayIdle(
                    chargingSessions,
                    previousEvSpot.getSpotType(),
                    previousEvSpot.getId(),
                    relocationTime,
                    evTariffConfig.getEvGraceMinutes(),
                    evTariffConfig.getEvIdlePerMin()
            );
            long accruedIdleMinutes = idleSummary.billableIdleMinutes();
            BigDecimal accruedIdleFee = idleSummary.idleFee();
            if (accruedIdleMinutes > 0 && idleSummary.targetStoppedSession().isPresent()) {
                chargingSessionRepository.updateIdleCharges(
                        connection,
                        idleSummary.targetStoppedSession().get().getId(),
                        (int) accruedIdleMinutes,
                        accruedIdleFee
                );
            }

            Vehicle relocatedVehicle = VehicleFactory.create(
                    activeTicket.getVehicleId(),
                    activeTicket.getLicensePlate(),
                    activeTicket.getVehicleType(),
                    false
            );
            RateType relocatedRateType = allocationStrategy.resolveBilledRateType(
                    relocatedVehicle, lockedStandardSpot, false
            );
            TariffConfig relocatedTariffSnapshot = tariffRepository.findByRateType(relocatedRateType)
                    .orElseThrow(() -> new DatabaseException(
                            "Missing tariff config for rate type " + relocatedRateType, null
                    ));

            spotRepository.updateStatus(connection, previousEvSpot.getId(), SpotStatus.AVAILABLE);
            spotRepository.updateStatus(connection, lockedStandardSpot.getId(), SpotStatus.OCCUPIED);
            ticketSegmentRepository.closeOpenSegments(connection, activeTicket.getId(), relocationTime);
            ticketSegmentRepository.openSegment(
                    connection, activeTicket.getId(), lockedStandardSpot.getId(), relocatedTariffSnapshot, relocationTime
            );
            ticketRepository.updateSpotAndRate(
                    connection, activeTicket.getId(), lockedStandardSpot.getId(), relocatedRateType
            );

            auditLogRepository.log(
                    connection,
                    actorUsername,
                    "RELOCATE_TO_STD",
                    activeTicket.getTicketCode(),
                    String.format(
                            "%s -> %s (Freed EV Bay, IdleMins=%d)",
                            previousEvSpot.getSpotCode(),
                            lockedStandardSpot.getSpotCode(),
                            accruedIdleMinutes
                    )
            );

            ParkingTicket updatedTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(
                    connection, activeTicket.getTicketCode()
            ).orElse(activeTicket);
            lockedStandardSpot.setStatus(SpotStatus.OCCUPIED);
            return new RelocationResult(
                    updatedTicket,
                    previousEvSpot.getSpotCode(),
                    lockedStandardSpot,
                    null,
                    accruedIdleMinutes,
                    accruedIdleFee
            );
        });
    }
}
