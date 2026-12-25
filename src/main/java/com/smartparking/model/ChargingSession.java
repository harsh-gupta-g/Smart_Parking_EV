package com.smartparking.model;

import com.smartparking.model.enums.ChargingStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class ChargingSession {

    private final long id;
    private final long ticketId;
    private final long spotId;
    private final String spotCode;
    private final BigDecimal chargerKw;
    private final BigDecimal ratePerKwh;
    private final LocalDateTime startTime;
    private final LocalDateTime endTime;
    private final BigDecimal kwhConsumed;
    private final BigDecimal energyFee;
    private final int idleMinutesBilled;
    private final BigDecimal idleFee;
    private final ChargingStatus status;

    public ChargingSession(
            long id,
            long ticketId,
            long spotId,
            String spotCode,
            BigDecimal chargerKw,
            BigDecimal ratePerKwh,
            LocalDateTime startTime,
            LocalDateTime endTime,
            BigDecimal kwhConsumed,
            BigDecimal energyFee,
            int idleMinutesBilled,
            BigDecimal idleFee,
            ChargingStatus status
    ) {
        this.id = id;
        this.ticketId = ticketId;
        this.spotId = spotId;
        this.spotCode = spotCode;
        this.chargerKw = chargerKw;
        this.ratePerKwh = ratePerKwh;
        this.startTime = startTime;
        this.endTime = endTime;
        this.kwhConsumed = kwhConsumed;
        this.energyFee = energyFee;
        this.idleMinutesBilled = idleMinutesBilled;
        this.idleFee = idleFee;
        this.status = status;
    }

    public long getId() {
        return id;
    }

    public long getTicketId() {
        return ticketId;
    }

    public long getSpotId() {
        return spotId;
    }

    public String getSpotCode() {
        return spotCode;
    }

    public BigDecimal getChargerKw() {
        return chargerKw;
    }

    public BigDecimal getRatePerKwh() {
        return ratePerKwh;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public BigDecimal getKwhConsumed() {
        return kwhConsumed;
    }

    public BigDecimal getEnergyFee() {
        return energyFee;
    }

    public int getIdleMinutesBilled() {
        return idleMinutesBilled;
    }

    public BigDecimal getIdleFee() {
        return idleFee;
    }

    public ChargingStatus getStatus() {
        return status;
    }
}

