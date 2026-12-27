package com.smartparking.model;

import com.smartparking.model.enums.SpotType;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record SpotTypeUtilization(
        SpotType spotType,
        int total,
        int available,
        int occupied,
        int maintenance
) {
    public BigDecimal occupancyPercent() {
        int activeCapacity = total - maintenance;
        if (activeCapacity <= 0) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(occupied * 100.0 / activeCapacity)
                .setScale(1, RoundingMode.HALF_UP);
    }
}
