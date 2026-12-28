package com.smartparking.strategy.pricing;

import com.smartparking.model.TariffConfig;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

public interface PricingStrategy {

    BigDecimal calculateParkingFee(
            TariffConfig tariffConfig,
            LocalDateTime entryTime,
            LocalDateTime exitTime,
            BigDecimal surgeMultiplier,
            boolean passApplied
    );

    default boolean isWeekendFlat() {
        return false;
    }

    static long calculateDurationMinutes(LocalDateTime entryTime, LocalDateTime exitTime) {
        long durationMinutes = Duration.between(entryTime, exitTime).toMinutes();
        if (durationMinutes < 0) {
            throw new IllegalArgumentException("Exit time cannot be before entry time");
        }
        return durationMinutes;
    }

    static long calculateBillableHours(long durationMinutes) {
        if (durationMinutes <= 0) {
            return 1L;
        }
        return (durationMinutes + 59L) / 60L;
    }
}
