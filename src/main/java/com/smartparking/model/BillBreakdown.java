package com.smartparking.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record BillBreakdown(
        ParkingTicket ticket,
        LocalDateTime exitTime,
        long durationMinutes,
        long billableHours,
        boolean weekendFlatApplied,
        BigDecimal parkingFee,
        BigDecimal chargingFee,
        BigDecimal idleFee,
        BigDecimal totalAmount
) {
}
