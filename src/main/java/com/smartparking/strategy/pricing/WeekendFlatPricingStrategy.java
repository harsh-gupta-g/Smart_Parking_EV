package com.smartparking.strategy.pricing;

import com.smartparking.model.TariffConfig;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

public class WeekendFlatPricingStrategy implements PricingStrategy {

    @Override
    public BigDecimal calculateParkingFee(
            TariffConfig tariffConfig,
            LocalDateTime entryTime,
            LocalDateTime exitTime,
            BigDecimal surgeMultiplier,
            boolean passApplied
    ) {
        PricingStrategy.calculateDurationMinutes(entryTime, exitTime);
        if (passApplied) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return tariffConfig.getWeekendFlatRate()
                .multiply(surgeMultiplier)
                .setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public boolean isWeekendFlat() {
        return true;
    }
}
