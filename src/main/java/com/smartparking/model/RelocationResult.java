package com.smartparking.model;

import java.math.BigDecimal;

public record RelocationResult(
        ParkingTicket ticket,
        String fromSpotCode,
        ParkingSpot toSpot,
        ChargingSession startedEvSession,
        long accruedIdleMinutes,
        BigDecimal accruedIdleFee
) {
}

