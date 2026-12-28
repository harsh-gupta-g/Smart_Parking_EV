package com.smartparking.strategy.pricing;

import com.smartparking.model.ChargingSession;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.SpotType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public final class EvBillingCalculator {

    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);

    public record IdleChargeSummary(
            Optional<ChargingSession> targetStoppedSession,
            long remainingGraceMinutes,
            long billableIdleMinutes,
            BigDecimal idleFee
    ) {
    }

    private EvBillingCalculator() {
    }

    public static BigDecimal estimateKwh(
            LocalDateTime startTime,
            LocalDateTime endTime,
            BigDecimal chargerKw
    ) {
        long elapsedMinutes = Duration.between(startTime, endTime).toMinutes();
        if (elapsedMinutes < 0) {
            throw new IllegalArgumentException("Charging end time cannot be before start time");
        }
        if (elapsedMinutes == 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal elapsedHours = BigDecimal.valueOf(elapsedMinutes)
                .divide(MINUTES_PER_HOUR, 6, RoundingMode.HALF_UP);
        return chargerKw.multiply(elapsedHours).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal calculateMaxDeliverableKwh(
            LocalDateTime startTime,
            LocalDateTime endTime,
            BigDecimal chargerKw
    ) {
        long elapsedSeconds = Duration.between(startTime, endTime).getSeconds();
        if (elapsedSeconds < 0) {
            throw new IllegalArgumentException("Charging end time cannot be before start time");
        }
        long ceilingMinutes = Math.max(1L, (elapsedSeconds + 59L) / 60L);
        BigDecimal maxHours = BigDecimal.valueOf(ceilingMinutes)
                .divide(MINUTES_PER_HOUR, 6, RoundingMode.HALF_UP);
        return chargerKw.multiply(maxHours).setScale(2, RoundingMode.CEILING);
    }

    public static BigDecimal calculateEnergyFee(BigDecimal kwhConsumed, BigDecimal ratePerKwh) {
        if (kwhConsumed.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("kWh consumed cannot be negative");
        }
        return kwhConsumed.multiply(ratePerKwh).setScale(2, RoundingMode.HALF_UP);
    }

    public static long calculateBillableIdleMinutes(
            LocalDateTime chargeEndTime,
            LocalDateTime evaluationTime,
            int graceMinutes
    ) {
        long minutesSinceStop = Duration.between(chargeEndTime, evaluationTime).toMinutes();
        if (minutesSinceStop < 0) {
            throw new IllegalArgumentException("Evaluation time cannot be before charging end time");
        }
        return Math.max(0L, minutesSinceStop - graceMinutes);
    }

    public static long calculateRemainingGraceMinutes(
            LocalDateTime chargeEndTime,
            LocalDateTime evaluationTime,
            int graceMinutes
    ) {
        long minutesSinceStop = Duration.between(chargeEndTime, evaluationTime).toMinutes();
        if (minutesSinceStop < 0) {
            return graceMinutes;
        }
        return Math.max(0L, graceMinutes - minutesSinceStop);
    }

    public static BigDecimal calculateIdleFee(long billableIdleMinutes, BigDecimal idleRatePerMinute) {
        if (billableIdleMinutes <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(billableIdleMinutes)
                .multiply(idleRatePerMinute)
                .setScale(2, RoundingMode.HALF_UP);
    }

    public static IdleChargeSummary evaluateLiveBayIdle(
            List<ChargingSession> chargingSessions,
            SpotType currentSpotType,
            long currentSpotId,
            LocalDateTime evaluationTime,
            int graceMinutes,
            BigDecimal idleRatePerMinute
    ) {
        BigDecimal zeroFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (chargingSessions == null || chargingSessions.isEmpty() || currentSpotType != SpotType.EV_CHARGING) {
            return new IdleChargeSummary(Optional.empty(), 0L, 0L, zeroFee);
        }

        boolean hasActiveSession = chargingSessions.stream()
                .anyMatch(session -> session.getStatus() == ChargingStatus.CHARGING);
        if (hasActiveSession) {
            return new IdleChargeSummary(Optional.empty(), 0L, 0L, zeroFee);
        }

        ChargingSession latestSession = chargingSessions.get(chargingSessions.size() - 1);
        if (latestSession.getStatus() != ChargingStatus.STOPPED
                || latestSession.getSpotId() != currentSpotId
                || latestSession.getEndTime() == null) {
            return new IdleChargeSummary(Optional.empty(), 0L, 0L, zeroFee);
        }

        long remainingGraceMinutes = calculateRemainingGraceMinutes(
                latestSession.getEndTime(), evaluationTime, graceMinutes
        );
        long billableIdleMinutes = calculateBillableIdleMinutes(
                latestSession.getEndTime(), evaluationTime, graceMinutes
        );
        BigDecimal idleFee = calculateIdleFee(billableIdleMinutes, idleRatePerMinute);
        return new IdleChargeSummary(
                Optional.of(latestSession),
                remainingGraceMinutes,
                billableIdleMinutes,
                idleFee
        );
    }
}
