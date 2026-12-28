package com.smartparking.model;

import com.smartparking.model.enums.WaitlistStatus;

import java.time.LocalDateTime;

public class EvWaitlistEntry {

    private final long id;
    private final long ticketId;
    private final String ticketCode;
    private final String licensePlate;
    private final long currentSpotId;
    private final String currentSpotCode;
    private final LocalDateTime queuedAt;
    private final LocalDateTime promotedAt;
    private final WaitlistStatus status;

    public EvWaitlistEntry(
            long id,
            long ticketId,
            String ticketCode,
            String licensePlate,
            long currentSpotId,
            String currentSpotCode,
            LocalDateTime queuedAt,
            LocalDateTime promotedAt,
            WaitlistStatus status
    ) {
        this.id = id;
        this.ticketId = ticketId;
        this.ticketCode = ticketCode;
        this.licensePlate = licensePlate;
        this.currentSpotId = currentSpotId;
        this.currentSpotCode = currentSpotCode;
        this.queuedAt = queuedAt;
        this.promotedAt = promotedAt;
        this.status = status;
    }

    public long getId() {
        return id;
    }

    public long getTicketId() {
        return ticketId;
    }

    public String getTicketCode() {
        return ticketCode;
    }

    public String getLicensePlate() {
        return licensePlate;
    }

    public long getCurrentSpotId() {
        return currentSpotId;
    }

    public String getCurrentSpotCode() {
        return currentSpotCode;
    }

    public LocalDateTime getQueuedAt() {
        return queuedAt;
    }

    public LocalDateTime getPromotedAt() {
        return promotedAt;
    }

    public WaitlistStatus getStatus() {
        return status;
    }
}

