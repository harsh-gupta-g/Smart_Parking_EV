package com.smartparking.model;

import com.smartparking.model.enums.ChargingStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record EvStatusSummary(
        ParkingTicket ticket,
        List<ChargingSession> sessions,
        ChargingSession activeSession,
        ChargingSession latestStoppedSession,
        BigDecimal estimatedCurrentKwh,
        long remainingGraceMinutes,
        long currentIdleMinutesBilled,
        BigDecimal currentIdleFee,
        int gracePeriodMinutes,
        BigDecimal idlePerMinuteRate,
        LocalDateTime evaluatedAt
) {
    public boolean isCurrentlyCharging() {
        return activeSession != null && activeSession.getStatus() == ChargingStatus.CHARGING;
    }
}

