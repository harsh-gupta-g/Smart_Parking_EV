package com.smartparking.model;

public record CheckInResult(
        ParkingTicket ticket,
        ParkingSpot spot,
        boolean overflowRateProtected,
        ChargingSession evSession,
        Integer waitlistPosition
) {
}
