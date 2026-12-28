package com.smartparking.model;

import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.TicketStatus;
import com.smartparking.model.enums.VehicleType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class ParkingTicket {

    private final long id;
    private final String ticketCode;
    private final long vehicleId;
    private final String licensePlate;
    private final VehicleType vehicleType;
    private final long spotId;
    private final String spotCode;
    private final SpotType spotType;
    private final int floorNumber;
    private final RateType billedRateType;
    private final BigDecimal surgeMultiplier;
    private final boolean passApplied;
    private final LocalDateTime entryTime;
    private final LocalDateTime exitTime;
    private final TicketStatus status;
    private final long createdByUserId;

    public ParkingTicket(
            long id,
            String ticketCode,
            long vehicleId,
            String licensePlate,
            VehicleType vehicleType,
            long spotId,
            String spotCode,
            SpotType spotType,
            int floorNumber,
            RateType billedRateType,
            BigDecimal surgeMultiplier,
            boolean passApplied,
            LocalDateTime entryTime,
            LocalDateTime exitTime,
            TicketStatus status,
            long createdByUserId
    ) {
        this.id = id;
        this.ticketCode = ticketCode;
        this.vehicleId = vehicleId;
        this.licensePlate = licensePlate;
        this.vehicleType = vehicleType;
        this.spotId = spotId;
        this.spotCode = spotCode;
        this.spotType = spotType;
        this.floorNumber = floorNumber;
        this.billedRateType = billedRateType;
        this.surgeMultiplier = surgeMultiplier;
        this.passApplied = passApplied;
        this.entryTime = entryTime;
        this.exitTime = exitTime;
        this.status = status;
        this.createdByUserId = createdByUserId;
    }

    public long getId() {
        return id;
    }

    public String getTicketCode() {
        return ticketCode;
    }

    public long getVehicleId() {
        return vehicleId;
    }

    public String getLicensePlate() {
        return licensePlate;
    }

    public VehicleType getVehicleType() {
        return vehicleType;
    }

    public long getSpotId() {
        return spotId;
    }

    public String getSpotCode() {
        return spotCode;
    }

    public SpotType getSpotType() {
        return spotType;
    }

    public int getFloorNumber() {
        return floorNumber;
    }

    public RateType getBilledRateType() {
        return billedRateType;
    }

    public BigDecimal getSurgeMultiplier() {
        return surgeMultiplier;
    }

    public boolean isPassApplied() {
        return passApplied;
    }

    public LocalDateTime getEntryTime() {
        return entryTime;
    }

    public LocalDateTime getExitTime() {
        return exitTime;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public long getCreatedByUserId() {
        return createdByUserId;
    }
}
