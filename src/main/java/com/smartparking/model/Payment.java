package com.smartparking.model;

import com.smartparking.model.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class Payment {

    private final long id;
    private final long ticketId;
    private final BigDecimal parkingFee;
    private final BigDecimal chargingFee;
    private final BigDecimal idleFee;
    private final BigDecimal totalAmount;
    private final PaymentMethod paymentMethod;
    private final LocalDateTime paidAt;
    private final long collectedByUserId;

    public Payment(
            long id,
            long ticketId,
            BigDecimal parkingFee,
            BigDecimal chargingFee,
            BigDecimal idleFee,
            BigDecimal totalAmount,
            PaymentMethod paymentMethod,
            LocalDateTime paidAt,
            long collectedByUserId
    ) {
        this.id = id;
        this.ticketId = ticketId;
        this.parkingFee = parkingFee;
        this.chargingFee = chargingFee;
        this.idleFee = idleFee;
        this.totalAmount = totalAmount;
        this.paymentMethod = paymentMethod;
        this.paidAt = paidAt;
        this.collectedByUserId = collectedByUserId;
    }

    public long getId() {
        return id;
    }

    public long getTicketId() {
        return ticketId;
    }

    public BigDecimal getParkingFee() {
        return parkingFee;
    }

    public BigDecimal getChargingFee() {
        return chargingFee;
    }

    public BigDecimal getIdleFee() {
        return idleFee;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public long getCollectedByUserId() {
        return collectedByUserId;
    }
}
