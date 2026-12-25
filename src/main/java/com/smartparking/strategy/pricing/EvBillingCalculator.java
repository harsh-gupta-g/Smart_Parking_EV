package com.smartparking.strategy.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;

public final class EvBillingCalculator {

    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);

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
}

