package com.smartparking.model;

import com.smartparking.model.enums.RateType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TicketSpotSegment(
        long id,
        long ticketId,
        long spotId,
        RateType rateType,
        BigDecimal baseFirst2Hrs,
        BigDecimal extraPerHour,
        BigDecimal weekendFlatRate,
        LocalDateTime startTime,
        LocalDateTime endTime
) {
    public TicketSpotSegment(
            long id,
            long ticketId,
            long spotId,
            RateType rateType,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {
        this(id, ticketId, spotId, rateType, null, null, null, startTime, endTime);
    }
}
