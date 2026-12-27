package com.smartparking.model;

import com.smartparking.model.enums.SpotType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MonthlyPassAndUtilizationTest {

    @Test
    void monthlyPassShouldValidateActiveFlagAndInclusiveDates() {
        LocalDate validFrom = LocalDate.of(2026, 12, 1);
        LocalDate validUntil = LocalDate.of(2026, 12, 31);
        MonthlyPass activePass = new MonthlyPass(1L, "MH12PASS01", "Alice", validFrom, validUntil, true);
        MonthlyPass inactivePass = new MonthlyPass(2L, "MH12PASS02", "Bob", validFrom, validUntil, false);

        assertFalse(activePass.isValidOn(LocalDate.of(2026, 11, 30)));
        assertTrue(activePass.isValidOn(validFrom));
        assertTrue(activePass.isValidOn(LocalDate.of(2026, 12, 19)));
        assertTrue(activePass.isValidOn(validUntil));
        assertFalse(activePass.isValidOn(LocalDate.of(2027, 1, 1)));
        assertFalse(inactivePass.isValidOn(LocalDate.of(2026, 12, 19)));
    }

    @Test
    void spotUtilizationShouldExcludeMaintenanceFromCapacity() {
        SpotTypeUtilization compactUtilization = new SpotTypeUtilization(SpotType.COMPACT, 5, 1, 3, 1);
        assertEquals(new BigDecimal("75.0"), compactUtilization.occupancyPercent());

        SpotTypeUtilization allMaintenanceUtilization = new SpotTypeUtilization(SpotType.LARGE, 2, 0, 0, 2);
        assertEquals(new BigDecimal("0.0"), allMaintenanceUtilization.occupancyPercent());
    }
}
