package com.smartparking.model;

public record CheckOutReceipt(
        BillBreakdown bill,
        Payment payment,
        String waitlistNotification
) {
}
