package com.smartparking.service;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.EvWaitlistEntry;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.RelocationResult;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.EvWaitlistRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.strategy.pricing.EvBillingCalculator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class EvWaitlistService {

    private static final Comparator<ParkingSpot> SPOT_ALLOCATION_ORDER =
            Comparator.comparingInt(ParkingSpot::getFloorNumber)
                    .thenComparing(ParkingSpot::getSpotCode);

    private final EvWaitlistRepository waitlistRepository;
    private final ParkingTicketRepository ticketRepository;
    private final ParkingSpotRepository spotRepository;
    private final ChargingSessionRepository chargingSessionRepository;
    private final AuditLogRepository auditLogRepository;
    private final ChargingService chargingService;

    public EvWaitlistService(
            EvWaitlistRepository waitlistRepository,
            ParkingTicketRepository ticketRepository,
            ParkingSpotRepository spotRepository,
            ChargingSessionRepository chargingSessionRepository,
            AuditLogRepository auditLogRepository,
            ChargingService chargingService
    ) {
        this.waitlistRepository = Objects.requireNonNull(waitlistRepository);
        this.ticketRepository = Objects.requireNonNull(ticketRepository);
        this.spotRepository = Objects.requireNonNull(spotRepository);
        this.chargingSessionRepository = Objects.requireNonNull(chargingSessionRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.chargingService = Objects.requireNonNull(chargingService);
    }

    public List<EvWaitlistEntry> getWaitingQueue() {
        return waitlistRepository.findAllWaitingOrdered();
    }

    public RelocationResult promoteNextWaitlistedToEvBay(String actorUsername)
            throws SpotOperationException {
        TariffConfig evTariffConfig = chargingService.getEvTariff();

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                EvWaitlistEntry headEntry = waitlistRepository.findHeadWaitingForUpdate(connection)
                        .orElseThrow(() -> new SpotOperationException("EV waitlist is currently empty."));

                ParkingTicket activeTicket = ticketRepository
                        .findActiveByCodeOrPlateForUpdate(connection, headEntry.getTicketCode())
                        .orElseThrow(() -> new SpotOperationException("Waitlisted ticket is no longer active."));

                ParkingSpot previousStagingSpot = spotRepository.findByIdForUpdate(connection, activeTicket.getSpotId())
                        .orElseThrow(() -> new SpotOperationException("Current staging spot not found."));

                List<ParkingSpot> allSpots = spotRepository.findAllOrdered(connection);
                ParkingSpot evCandidate = allSpots.stream()
                        .filter(parkingSpot -> parkingSpot.getSpotType() == SpotType.EV_CHARGING)
                        .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.AVAILABLE)
                        .min(SPOT_ALLOCATION_ORDER)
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
                connection.commit();

                ParkingTicket updatedTicket = ticketRepository.findActiveByCodeOrPlate(activeTicket.getTicketCode())
                        .orElse(activeTicket);
                lockedEvSpot.setStatus(SpotStatus.OCCUPIED);
                return new RelocationResult(
                        updatedTicket,
                        previousStagingSpot.getSpotCode(),
                        lockedEvSpot,
                        startedSession,
                        0L,
                        BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                );
            } catch (SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed during EV waitlist promotion", sqlException);
        }
    }

    public RelocationResult relocateChargedEvToStandardSpot(String actorUsername, String rawTicketCodeOrPlate)
            throws ValidationException, SpotOperationException {
        if (rawTicketCodeOrPlate == null || rawTicketCodeOrPlate.isBlank()) {
            throw new ValidationException("Ticket code or license plate cannot be blank.");
        }
        String lookupKey = rawTicketCodeOrPlate.trim().toUpperCase().replaceAll("\\s+", "");
        TariffConfig evTariffConfig = chargingService.getEvTariff();

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(connection, lookupKey)
                        .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));

                if (activeTicket.getSpotType() != SpotType.EV_CHARGING) {
                    throw new SpotOperationException(
                            "Ticket " + activeTicket.getTicketCode()
                                    + " is not currently parked on an EV_CHARGING bay."
                    );
                }

                if (chargingSessionRepository.findActiveByTicketIdForUpdate(connection, activeTicket.getId()).isPresent()) {
                    throw new SpotOperationException(
                            "Stop the active EV charging session before relocating off the EV bay."
                    );
                }

                ParkingSpot previousEvSpot = spotRepository.findByIdForUpdate(connection, activeTicket.getSpotId())
                        .orElseThrow(() -> new SpotOperationException("Current EV spot not found."));

                List<ParkingSpot> allSpots = spotRepository.findAllOrdered(connection);
                ParkingSpot standardCandidate = findBestStandardSpot(allSpots)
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
                long accruedIdleMinutes = 0L;
                BigDecimal accruedIdleFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

                List<ChargingSession> chargingSessions =
                        chargingSessionRepository.findByTicketIdForUpdate(connection, activeTicket.getId());
                if (!chargingSessions.isEmpty()) {
                    ChargingSession latestSession = chargingSessions.get(chargingSessions.size() - 1);
                    if (latestSession.getStatus() == ChargingStatus.STOPPED
                            && latestSession.getSpotId() == previousEvSpot.getId()
                            && latestSession.getEndTime() != null) {
                        accruedIdleMinutes = EvBillingCalculator.calculateBillableIdleMinutes(
                                latestSession.getEndTime(), relocationTime, evTariffConfig.getEvGraceMinutes()
                        );
                        accruedIdleFee = EvBillingCalculator.calculateIdleFee(
                                accruedIdleMinutes, evTariffConfig.getEvIdlePerMin()
                        );
                        if (accruedIdleMinutes > 0) {
                            chargingSessionRepository.updateIdleCharges(
                                    connection, latestSession.getId(), (int) accruedIdleMinutes, accruedIdleFee
                            );
                        }
                    }
                }

                spotRepository.updateStatus(connection, previousEvSpot.getId(), SpotStatus.AVAILABLE);
                spotRepository.updateStatus(connection, lockedStandardSpot.getId(), SpotStatus.OCCUPIED);
                ticketRepository.updateSpotAndRate(
                        connection, activeTicket.getId(), lockedStandardSpot.getId(), RateType.COMPACT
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
                connection.commit();

                ParkingTicket updatedTicket = ticketRepository.findActiveByCodeOrPlate(activeTicket.getTicketCode())
                        .orElse(activeTicket);
                lockedStandardSpot.setStatus(SpotStatus.OCCUPIED);
                return new RelocationResult(
                        updatedTicket,
                        previousEvSpot.getSpotCode(),
                        lockedStandardSpot,
                        null,
                        accruedIdleMinutes,
                        accruedIdleFee
                );
            } catch (SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed during EV relocation to standard spot", sqlException);
        }
    }

    private Optional<ParkingSpot> findBestStandardSpot(List<ParkingSpot> allSpots) {
        return allSpots.stream()
                .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.AVAILABLE)
                .filter(parkingSpot -> parkingSpot.getSpotType() == SpotType.COMPACT)
                .min(SPOT_ALLOCATION_ORDER)
                .or(() -> allSpots.stream()
                        .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.AVAILABLE)
                        .filter(parkingSpot -> parkingSpot.getSpotType() == SpotType.LARGE)
                        .min(SPOT_ALLOCATION_ORDER));
    }
}
