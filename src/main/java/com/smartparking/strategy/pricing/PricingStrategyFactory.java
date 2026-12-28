package com.smartparking.strategy.pricing;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class PricingStrategyFactory {

    private static final PricingStrategy HOURLY_TIERED_STRATEGY = new HourlyTieredPricingStrategy();
    private static final PricingStrategy WEEKEND_FLAT_STRATEGY = new WeekendFlatPricingStrategy();

    private PricingStrategyFactory() {
    }

    public static PricingStrategy resolve(
            LocalDateTime entryTime,
            LocalDateTime exitTime,
            boolean weekendFlatEnabled
    ) {
        if (weekendFlatEnabled && isSameWeekend(entryTime, exitTime)) {
            return WEEKEND_FLAT_STRATEGY;
        }
        return HOURLY_TIERED_STRATEGY;
    }

    private static boolean isSameWeekend(LocalDateTime entryTime, LocalDateTime exitTime) {
        if (entryTime == null || exitTime == null || exitTime.isBefore(entryTime)) {
            return false;
        }
        LocalDate entryDate = entryTime.toLocalDate();
        LocalDate exitDate = exitTime.toLocalDate();
        DayOfWeek entryDayOfWeek = entryDate.getDayOfWeek();

        if (entryDayOfWeek == DayOfWeek.SATURDAY) {
            return exitDate.equals(entryDate) || exitDate.equals(entryDate.plusDays(1));
        }
        if (entryDayOfWeek == DayOfWeek.SUNDAY) {
            return exitDate.equals(entryDate);
        }
        return false;
    }
}
