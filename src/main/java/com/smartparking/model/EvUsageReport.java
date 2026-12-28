package com.smartparking.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record EvUsageReport(
        LocalDate reportDate,
        int totalSessions,
        int activeChargingNow,
        BigDecimal totalKwhDelivered,
        BigDecimal totalEnergyRevenue,
        int totalIdleMinutesBilled,
        BigDecimal totalIdleRevenue,
        int totalWaitlistPromotions
) {
}
