package com.smartparking.strategy.pricing;

import com.smartparking.model.ChargingSession;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.strategy.pricing.EvBillingCalculator.IdleChargeSummary;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvBillingCalculatorTest {

    @Test
    void estimateKwhShouldScaleByElapsedMinutesAndChargerKw() {
        LocalDateTime startTime = LocalDateTime.of(2026, 12, 18, 10, 0);
        LocalDateTime endTimeThirtyMinutes = LocalDateTime.of(2026, 12, 18, 10, 30);
        LocalDateTime endTimeFortyFiveMinutes = LocalDateTime.of(2026, 12, 18, 10, 45);

        assertEquals(
                new BigDecimal("25.00"),
                EvBillingCalculator.estimateKwh(startTime, endTimeThirtyMinutes, new BigDecimal("50.00"))
        );
        assertEquals(
                new BigDecimal("5.25"),
                EvBillingCalculator.estimateKwh(startTime, endTimeFortyFiveMinutes, new BigDecimal("7.00"))
        );
    }

    @Test
    void calculateEnergyFeeShouldMultiplyKwhAndTariffRate() {
        BigDecimal energyFee = EvBillingCalculator.calculateEnergyFee(
                new BigDecimal("18.50"),
                new BigDecimal("15.00")
        );
        assertEquals(new BigDecimal("277.50"), energyFee);
    }

    @Test
    void gracePeriodShouldProtectDriverWithin15MinutesAndChargeIdleFeeAfterwards() {
        LocalDateTime chargeEndTime = LocalDateTime.of(2026, 12, 18, 11, 0);
        BigDecimal idleRatePerMinute = new BigDecimal("5.00");

        LocalDateTime tenMinutesLater = LocalDateTime.of(2026, 12, 18, 11, 10);
        assertEquals(5L, EvBillingCalculator.calculateRemainingGraceMinutes(chargeEndTime, tenMinutesLater, 15));
        assertEquals(0L, EvBillingCalculator.calculateBillableIdleMinutes(chargeEndTime, tenMinutesLater, 15));
        assertEquals(new BigDecimal("0.00"), EvBillingCalculator.calculateIdleFee(0L, idleRatePerMinute));

        LocalDateTime fifteenMinutesLater = LocalDateTime.of(2026, 12, 18, 11, 15);
        assertEquals(0L, EvBillingCalculator.calculateRemainingGraceMinutes(chargeEndTime, fifteenMinutesLater, 15));
        assertEquals(0L, EvBillingCalculator.calculateBillableIdleMinutes(chargeEndTime, fifteenMinutesLater, 15));

        LocalDateTime thirtySevenMinutesLater = LocalDateTime.of(2026, 12, 18, 11, 37);
        long billableIdleMinutes = EvBillingCalculator.calculateBillableIdleMinutes(
                chargeEndTime, thirtySevenMinutesLater, 15
        );
        assertEquals(22L, billableIdleMinutes);
        assertEquals(
                new BigDecimal("110.00"),
                EvBillingCalculator.calculateIdleFee(billableIdleMinutes, idleRatePerMinute)
        );
    }

    @Test
    void invalidInputsShouldThrowIllegalArgumentException() {
        LocalDateTime startTime = LocalDateTime.of(2026, 12, 18, 12, 0);
        LocalDateTime earlierTime = LocalDateTime.of(2026, 12, 18, 11, 50);

        assertThrows(
                IllegalArgumentException.class,
                () -> EvBillingCalculator.estimateKwh(startTime, earlierTime, new BigDecimal("50.00"))
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> EvBillingCalculator.calculateEnergyFee(new BigDecimal("-1.0"), new BigDecimal("15.00"))
        );
    }

    @Test
    void maxDeliverableKwhShouldScaleByChargerRatingAndElapsedMinutes() {
        LocalDateTime startTime = LocalDateTime.of(2026, 12, 18, 10, 0, 0);
        LocalDateTime twoHoursLater = LocalDateTime.of(2026, 12, 18, 12, 0, 0);
        LocalDateTime thirtySecondsLater = LocalDateTime.of(2026, 12, 18, 10, 0, 30);

        assertEquals(
                new BigDecimal("14.00"),
                EvBillingCalculator.calculateMaxDeliverableKwh(startTime, twoHoursLater, new BigDecimal("7.0"))
        );
        assertTrue(
                EvBillingCalculator.calculateMaxDeliverableKwh(startTime, thirtySecondsLater, new BigDecimal("7.0"))
                        .compareTo(BigDecimal.ZERO) > 0
        );
    }

    @Test
    void evaluateLiveBayIdleShouldApplyOnlyToLatestStoppedSessionOnCurrentEvSpot() {
        LocalDateTime stopTime = LocalDateTime.of(2026, 12, 18, 11, 0);
        LocalDateTime evaluationTime = LocalDateTime.of(2026, 12, 18, 11, 35);
        ChargingSession stoppedSession = new ChargingSession(
                1L, 10L, 5L, "F1-EV01", new BigDecimal("7.0"), new BigDecimal("12.00"),
                LocalDateTime.of(2026, 12, 18, 10, 0), stopTime,
                new BigDecimal("7.00"), new BigDecimal("84.00"), 0, BigDecimal.ZERO, ChargingStatus.STOPPED
        );

        IdleChargeSummary onEvBay = EvBillingCalculator.evaluateLiveBayIdle(
                List.of(stoppedSession), SpotType.EV_CHARGING, 5L, evaluationTime, 15, new BigDecimal("2.00")
        );
        assertTrue(onEvBay.targetStoppedSession().isPresent());
        assertEquals(20L, onEvBay.billableIdleMinutes());
        assertEquals(new BigDecimal("40.00"), onEvBay.idleFee());

        IdleChargeSummary afterRelocation = EvBillingCalculator.evaluateLiveBayIdle(
                List.of(stoppedSession), SpotType.COMPACT, 2L, evaluationTime, 15, new BigDecimal("2.00")
        );
        assertTrue(afterRelocation.targetStoppedSession().isEmpty());
        assertEquals(0L, afterRelocation.billableIdleMinutes());
        assertEquals(new BigDecimal("0.00"), afterRelocation.idleFee());
    }
}
