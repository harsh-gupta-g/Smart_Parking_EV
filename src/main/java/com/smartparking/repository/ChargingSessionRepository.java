package com.smartparking.repository;

import com.smartparking.model.ChargingSession;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ChargingSessionRepository {

    List<ChargingSession> findByTicketId(long ticketId);

    List<ChargingSession> findByTicketIdForUpdate(Connection connection, long ticketId);

    Optional<ChargingSession> findActiveByTicketIdForUpdate(Connection connection, long ticketId);

    ChargingSession save(Connection connection, ChargingSession sessionDraft);

    void stopSession(
            Connection connection,
            long sessionId,
            LocalDateTime endTime,
            BigDecimal kwhConsumed,
            BigDecimal energyFee
    );

    void updateIdleCharges(
            Connection connection,
            long sessionId,
            int idleMinutesBilled,
            BigDecimal idleFee
    );
}

