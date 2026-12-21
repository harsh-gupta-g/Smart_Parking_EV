package com.smartparking.strategy.pricing;

import java.time.DayOfWeek;
import java.time.LocalDateTime;

public final class PricingStrategyFactory {

    private static final PricingStrategy HOURLY_TIERED_STRATEGY = new HourlyTieredPricingStrategy();
    private static final PricingStrategy WEEKEND_FLAT_STRATEGY = new WeekendFlatPricingStrategy();

    private PricingStrategyFactory() {
    }

    public static PricingStrategy resolve(LocalDateTime entryTime, boolean weekendFlatEnabled) {
        if (weekendFlatEnabled) {
            DayOfWeek entryDayOfWeek = entryTime.getDayOfWeek();
            if (entryDayOfWeek == DayOfWeek.SATURDAY || entryDayOfWeek == DayOfWeek.SUNDAY) {
                return WEEKEND_FLAT_STRATEGY;
            }
        }
        return HOURLY_TIERED_STRATEGY;
    }
}
