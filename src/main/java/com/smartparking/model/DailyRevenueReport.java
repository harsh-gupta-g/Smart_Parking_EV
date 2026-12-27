package com.smartparking.model;

import com.smartparking.model.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

public record DailyRevenueReport(
        LocalDate reportDate,
        int totalCheckOuts,
        int passHolderCheckOuts,
        BigDecimal parkingRevenue,
        BigDecimal evEnergyRevenue,
        BigDecimal evIdleRevenue,
        BigDecimal grandTotal,
        Map<PaymentMethod, BigDecimal> byPaymentMethod
) {
}
