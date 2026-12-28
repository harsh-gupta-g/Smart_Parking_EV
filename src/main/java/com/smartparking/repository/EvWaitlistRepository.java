package com.smartparking.repository;

import com.smartparking.model.EvWaitlistEntry;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EvWaitlistRepository {

    List<EvWaitlistEntry> findAllWaitingOrdered();

    Optional<EvWaitlistEntry> findHeadWaitingForUpdate(Connection connection);

    Optional<EvWaitlistEntry> findWaitingByTicketIdForUpdate(Connection connection, long ticketId);

    int countWaiting(Connection connection);

    EvWaitlistEntry save(
            Connection connection,
            long ticketId,
            String ticketCode,
            String licensePlate,
            long currentSpotId,
            String currentSpotCode,
            LocalDateTime queuedAt
    );

    void markPromoted(Connection connection, long waitlistId, LocalDateTime promotedAt);

    void markCancelledByTicketId(Connection connection, long ticketId);
}

