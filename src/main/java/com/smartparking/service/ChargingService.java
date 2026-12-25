package com.smartparking.service;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.EvStatusSummary;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.TariffRepository;
import com.smartparking.strategy.pricing.EvBillingCalculator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

public class ChargingService {

    private final ParkingTicketRepository ticketRepository;
    private final ParkingSpotRepository spotRepository;
    private final ChargingSessionRepository chargingSessionRepository;
    private final TariffRepository tariffRepository;
    private final AuditLogRepository auditLogRepository;

    public ChargingService(
            ParkingTicketRepository ticketRepository,
            ParkingSpotRepository spotRepository,
            ChargingSessionRepository chargingSessionRepository,
            TariffRepository tariffRepository,
            AuditLogRepository auditLogRepository
    ) {
        this.ticketRepository = Objects.requireNonNull(ticketRepository);
        this.spotRepository = Objects.requireNonNull(spotRepository);
        this.chargingSessionRepository = Objects.requireNonNull(chargingSessionRepository);
        this.tariffRepository = Objects.requireNonNull(tariffRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
    }

    public EvStatusSummary getChargingStatus(String rawTicketCodeOrPlate)
            throws ValidationException, SpotOperationException {
        String lookupKey = normalizeLookupKey(rawTicketCodeOrPlate);
        ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlate(lookupKey)
                .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));

        TariffConfig evTariffConfig = getEvTariff();
        List<ChargingSession> chargingSessions = chargingSessionRepository.findByTicketId(activeTicket.getId());
        LocalDateTime evaluationTime = LocalDateTime.now();

        ChargingSession activeSession = chargingSessions.stream()
                .filter(session -> session.getStatus() == ChargingStatus.CHARGING)
                .findFirst()
                .orElse(null);

        ChargingSession latestStoppedSession = chargingSessions.stream()
                .filter(session -> session.getStatus() == ChargingStatus.STOPPED)
                .reduce((firstSession, secondSession) -> secondSession)
                .orElse(null);

        BigDecimal estimatedCurrentKwh = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        long remainingGraceMinutes = 0L;
        long currentIdleMinutes = 0L;
        BigDecimal currentIdleFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (activeSession != null) {
            estimatedCurrentKwh = EvBillingCalculator.estimateKwh(
                    activeSession.getStartTime(),
                    evaluationTime,
                    activeSession.getChargerKw()
            );
        } else if (latestStoppedSession != null
                && activeTicket.getSpotType() == SpotType.EV_CHARGING
                && latestStoppedSession.getSpotId() == activeTicket.getSpotId()
                && latestStoppedSession.getEndTime() != null) {
            remainingGraceMinutes = EvBillingCalculator.calculateRemainingGraceMinutes(
                    latestStoppedSession.getEndTime(),
                    evaluationTime,
                    evTariffConfig.getEvGraceMinutes()
            );
            currentIdleMinutes = EvBillingCalculator.calculateBillableIdleMinutes(
                    latestStoppedSession.getEndTime(),
                    evaluationTime,
                    evTariffConfig.getEvGraceMinutes()
            );
            currentIdleFee = EvBillingCalculator.calculateIdleFee(
                    currentIdleMinutes, evTariffConfig.getEvIdlePerMin()
            );
        }

        return new EvStatusSummary(
                activeTicket,
                chargingSessions,
                activeSession,
                latestStoppedSession,
                estimatedCurrentKwh,
                remainingGraceMinutes,
                currentIdleMinutes,
                currentIdleFee,
                evTariffConfig.getEvGraceMinutes(),
                evTariffConfig.getEvIdlePerMin(),
                evaluationTime
        );
    }

    public ChargingSession startCharging(String actorUsername, String rawTicketCodeOrPlate)
            throws ValidationException, SpotOperationException {
        String lookupKey = normalizeLookupKey(rawTicketCodeOrPlate);
        TariffConfig evTariffConfig = getEvTariff();

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(connection, lookupKey)
                        .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));

                if (activeTicket.getSpotType() != SpotType.EV_CHARGING) {
                    throw new SpotOperationException(
                            "Spot " + activeTicket.getSpotCode()
                                    + " is " + activeTicket.getSpotType()
                                    + ", not an EV charging bay."
                    );
                }

                if (chargingSessionRepository.findActiveByTicketIdForUpdate(connection, activeTicket.getId()).isPresent()) {
                    throw new SpotOperationException(
                            "Ticket " + activeTicket.getTicketCode() + " already has an active EV charging session."
                    );
                }

                ParkingSpot assignedSpot = spotRepository.findByIdForUpdate(connection, activeTicket.getSpotId())
                        .orElseThrow(() -> new SpotOperationException("Assigned EV spot not found."));

                ChargingSession createdSession = startSessionInTransaction(
                        connection,
                        activeTicket.getId(),
                        assignedSpot,
                        evTariffConfig,
                        LocalDateTime.now()
                );

                auditLogRepository.log(
                        connection,
                        actorUsername,
                        "EV_START",
                        activeTicket.getTicketCode(),
                        String.format("Spot=%s, Charger=%.1fkW", assignedSpot.getSpotCode(), assignedSpot.getChargerKw())
                );
                connection.commit();
                return createdSession;
            } catch (SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while starting EV charging", sqlException);
        }
    }

    public ChargingSession stopCharging(
            String actorUsername,
            String rawTicketCodeOrPlate,
            BigDecimal manualKwhOrNull
    ) throws ValidationException, SpotOperationException {
        String lookupKey = normalizeLookupKey(rawTicketCodeOrPlate);
        if (manualKwhOrNull != null && manualKwhOrNull.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Meter kWh cannot be negative.");
        }

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ParkingTicket activeTicket = ticketRepository.findActiveByCodeOrPlateForUpdate(connection, lookupKey)
                        .orElseThrow(() -> new SpotOperationException("No active ticket found for '" + lookupKey + "'."));

                ChargingSession activeSession = chargingSessionRepository
                        .findActiveByTicketIdForUpdate(connection, activeTicket.getId())
                        .orElseThrow(() -> new SpotOperationException(
                                "Ticket " + activeTicket.getTicketCode() + " has no active EV charging session."
                        ));

                ChargingSession stoppedSession = stopSessionInTransaction(
                        connection,
                        activeSession,
                        manualKwhOrNull,
                        LocalDateTime.now()
                );

                auditLogRepository.log(
                        connection,
                        actorUsername,
                        "EV_STOP",
                        activeTicket.getTicketCode(),
                        String.format(
                                "kWh=%.2f, EnergyFee=%.2f",
                                stoppedSession.getKwhConsumed(),
                                stoppedSession.getEnergyFee()
                        )
                );
                connection.commit();
                return stoppedSession;
            } catch (SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while stopping EV charging", sqlException);
        }
    }

    public ChargingSession startSessionInTransaction(
            Connection connection,
            long ticketId,
            ParkingSpot evSpot,
            TariffConfig evTariffConfig,
            LocalDateTime startTime
    ) {
        BigDecimal zeroAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        ChargingSession sessionDraft = new ChargingSession(
                0L,
                ticketId,
                evSpot.getId(),
                evSpot.getSpotCode(),
                evSpot.getChargerKw(),
                evTariffConfig.getEvPerKwh(),
                startTime,
                null,
                zeroAmount,
                zeroAmount,
                0,
                zeroAmount,
                ChargingStatus.CHARGING
        );
        return chargingSessionRepository.save(connection, sessionDraft);
    }

    public ChargingSession stopSessionInTransaction(
            Connection connection,
            ChargingSession activeSession,
            BigDecimal manualKwhOrNull,
            LocalDateTime endTime
    ) {
        BigDecimal kwhConsumed = manualKwhOrNull != null
                ? manualKwhOrNull.setScale(2, RoundingMode.HALF_UP)
                : EvBillingCalculator.estimateKwh(
                        activeSession.getStartTime(),
                        endTime,
                        activeSession.getChargerKw()
                );
        BigDecimal energyFee = EvBillingCalculator.calculateEnergyFee(kwhConsumed, activeSession.getRatePerKwh());

        chargingSessionRepository.stopSession(connection, activeSession.getId(), endTime, kwhConsumed, energyFee);
        return new ChargingSession(
                activeSession.getId(),
                activeSession.getTicketId(),
                activeSession.getSpotId(),
                activeSession.getSpotCode(),
                activeSession.getChargerKw(),
                activeSession.getRatePerKwh(),
                activeSession.getStartTime(),
                endTime,
                kwhConsumed,
                energyFee,
                activeSession.getIdleMinutesBilled(),
                activeSession.getIdleFee(),
                ChargingStatus.STOPPED
        );
    }

    public TariffConfig getEvTariff() {
        return tariffRepository.findByRateType(RateType.EV_BAY)
                .orElseThrow(() -> new DatabaseException("Missing EV_BAY configuration in tariff_configs", null));
    }

    private String normalizeLookupKey(String rawLookupKey) throws ValidationException {
        if (rawLookupKey == null || rawLookupKey.isBlank()) {
            throw new ValidationException("Ticket code or license plate cannot be blank.");
        }
        return rawLookupKey.trim().toUpperCase().replaceAll("\\s+", "");
    }
}
