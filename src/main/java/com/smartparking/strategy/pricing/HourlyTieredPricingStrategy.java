package com.smartparking.strategy.pricing;

import com.smartparking.model.TariffConfig;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

public class HourlyTieredPricingStrategy implements PricingStrategy {

    private static final long BASE_DURATION_HOURS = 2L;

    @Override
    public BigDecimal calculateParkingFee(
            TariffConfig tariffConfig,
            LocalDateTime entryTime,
            LocalDateTime exitTime,
            BigDecimal surgeMultiplier,
            boolean passApplied
    ) {
        long durationMinutes = PricingStrategy.calculateDurationMinutes(entryTime, exitTime);
        if (passApplied) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        long billableHours = PricingStrategy.calculateBillableHours(durationMinutes);
        BigDecimal parkingFee = tariffConfig.getBaseFirst2Hrs();
        if (billableHours > BASE_DURATION_HOURS) {
            BigDecimal extraHours = BigDecimal.valueOf(billableHours - BASE_DURATION_HOURS);
            parkingFee = parkingFee.add(tariffConfig.getExtraPerHour().multiply(extraHours));
        }
        return parkingFee.multiply(surgeMultiplier).setScale(2, RoundingMode.HALF_UP);
    }
}
