package com.smartparking.repository;

import com.smartparking.model.TariffConfig;
import com.smartparking.model.TicketSpotSegment;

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
            TariffConfig tariffSnapshot,
            LocalDateTime startTime
    );

    void closeOpenSegments(Connection connection, long ticketId, LocalDateTime endTime);
}
