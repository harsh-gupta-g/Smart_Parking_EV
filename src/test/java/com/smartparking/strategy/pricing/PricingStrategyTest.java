package com.smartparking.strategy.pricing;

import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.RateType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PricingStrategyTest {

    private final TariffConfig compactTariff = new TariffConfig(
            1L,
            RateType.COMPACT,
            new BigDecimal("40.00"),
            new BigDecimal("20.00"),
            new BigDecimal("120.00"),
            BigDecimal.ZERO,
            15,
            BigDecimal.ZERO
    );

    @Test
    void shortWeekdayStayShouldChargeBaseFirst2Hours() {
        LocalDateTime entryTime = LocalDateTime.of(2026, 12, 17, 10, 0);
        LocalDateTime exitTime = LocalDateTime.of(2026, 12, 17, 10, 15);
        PricingStrategy pricingStrategy = PricingStrategyFactory.resolve(entryTime, exitTime, true);

        assertFalse(pricingStrategy.isWeekendFlat());
        assertEquals(1L, PricingStrategy.calculateBillableHours(15));
        assertEquals(
                new BigDecimal("40.00"),
                pricingStrategy.calculateParkingFee(compactTariff, entryTime, exitTime, BigDecimal.ONE, false)
        );
    }

    @Test
    void stayOver2HoursShouldRoundUpHoursAndApplySurge() {
        LocalDateTime entryTime = LocalDateTime.of(2026, 12, 17, 10, 0);
        LocalDateTime exitTime = LocalDateTime.of(2026, 12, 17, 12, 18);
        PricingStrategy pricingStrategy = PricingStrategyFactory.resolve(entryTime, exitTime, true);

        assertEquals(
                new BigDecimal("60.00"),
                pricingStrategy.calculateParkingFee(compactTariff, entryTime, exitTime, BigDecimal.ONE, false)
        );
        assertEquals(
                new BigDecimal("75.00"),
                pricingStrategy.calculateParkingFee(
                        compactTariff, entryTime, exitTime, new BigDecimal("1.25"), false
                )
        );
    }

    @Test
    void monthlyPassShouldWaiveParkingFee() {
        LocalDateTime entryTime = LocalDateTime.of(2026, 12, 17, 10, 0);
        LocalDateTime exitTime = LocalDateTime.of(2026, 12, 17, 16, 0);
        PricingStrategy pricingStrategy = PricingStrategyFactory.resolve(entryTime, exitTime, true);

        assertEquals(
                new BigDecimal("0.00"),
                pricingStrategy.calculateParkingFee(
                        compactTariff, entryTime, exitTime, new BigDecimal("1.25"), true
                )
        );
    }

    @Test
    void weekendEntryShouldUseFlatRateWhenEnabled() {
        LocalDateTime saturdayEntryTime = LocalDateTime.of(2026, 12, 19, 9, 0);
        LocalDateTime saturdayExitTime = LocalDateTime.of(2026, 12, 19, 17, 30);

        PricingStrategy weekendStrategy = PricingStrategyFactory.resolve(
                saturdayEntryTime, saturdayExitTime, true
        );
        assertTrue(weekendStrategy.isWeekendFlat());
        assertEquals(
                new BigDecimal("120.00"),
                weekendStrategy.calculateParkingFee(
                        compactTariff, saturdayEntryTime, saturdayExitTime, BigDecimal.ONE, false
                )
        );

        PricingStrategy disabledWeekendStrategy = PricingStrategyFactory.resolve(
                saturdayEntryTime, saturdayExitTime, false
        );
        assertFalse(disabledWeekendStrategy.isWeekendFlat());
        assertEquals(
                new BigDecimal("180.00"),
                disabledWeekendStrategy.calculateParkingFee(
                        compactTariff, saturdayEntryTime, saturdayExitTime, BigDecimal.ONE, false
                )
        );
    }

    @Test
    void saturdayEntrySundayExitShouldUseWeekendFlatRate() {
        LocalDateTime saturdayEntryTime = LocalDateTime.of(2026, 12, 19, 22, 0);
        LocalDateTime sundayExitTime = LocalDateTime.of(2026, 12, 20, 10, 0);

        PricingStrategy pricingStrategy = PricingStrategyFactory.resolve(
                saturdayEntryTime, sundayExitTime, true
        );
        assertTrue(pricingStrategy.isWeekendFlat());
        assertEquals(
                new BigDecimal("120.00"),
                pricingStrategy.calculateParkingFee(
                        compactTariff, saturdayEntryTime, sundayExitTime, BigDecimal.ONE, false
                )
        );
    }

    @Test
    void sundayEntryWednesdayExitShouldUseHourlyRate() {
        LocalDateTime sundayEntryTime = LocalDateTime.of(2026, 12, 20, 23, 50);
        LocalDateTime wednesdayExitTime = LocalDateTime.of(2026, 12, 23, 0, 50);

        PricingStrategy pricingStrategy = PricingStrategyFactory.resolve(
                sundayEntryTime, wednesdayExitTime, true
        );
        assertFalse(pricingStrategy.isWeekendFlat());
        assertEquals(
                new BigDecimal("980.00"),
                pricingStrategy.calculateParkingFee(
                        compactTariff, sundayEntryTime, wednesdayExitTime, BigDecimal.ONE, false
                )
        );
    }

    @Test
    void nextWeekendExitShouldNotUseWeekendFlatRate() {
        LocalDateTime saturdayEntryTime = LocalDateTime.of(2026, 12, 19, 10, 0);
        LocalDateTime nextSaturdayExitTime = LocalDateTime.of(2026, 12, 26, 10, 0);

        PricingStrategy pricingStrategy = PricingStrategyFactory.resolve(
                saturdayEntryTime, nextSaturdayExitTime, true
        );
        assertFalse(pricingStrategy.isWeekendFlat());
    }
}
