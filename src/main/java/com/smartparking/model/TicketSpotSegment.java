package com.smartparking.model;

import com.smartparking.model.enums.RateType;

import java.time.LocalDateTime;

public record TicketSpotSegment(
        long id,
        long ticketId,
        long spotId,
        RateType rateType,
        LocalDateTime startTime,
        LocalDateTime endTime
) {
}
