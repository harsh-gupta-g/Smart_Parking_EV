package com.smartparking.repository;

import com.smartparking.model.TicketSpotSegment;
import com.smartparking.model.enums.RateType;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;

public interface TicketSegmentRepository {

    List<TicketSpotSegment> findByTicketId(long ticketId);

    List<TicketSpotSegment> findByTicketIdForUpdate(Connection connection, long ticketId);

    TicketSpotSegment openSegment(
            Connection connection,
            long ticketId,
            long spotId,
            RateType rateType,
            LocalDateTime startTime
    );

    void closeOpenSegments(Connection connection, long ticketId, LocalDateTime endTime);
}
