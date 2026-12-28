package com.smartparking.ui;

import com.smartparking.model.DailyRevenueReport;
import com.smartparking.model.EvUsageReport;
import com.smartparking.model.MonthlyPass;
import com.smartparking.model.SpotTypeUtilization;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class AdminReportPrinter {

    private AdminReportPrinter() {
    }

    public static void printTariffsAndSettings(
            List<TariffConfig> tariffConfigs,
            Map<String, String> systemSettings
    ) {
        System.out.println();
        System.out.println("======================= TARIFF CONFIGURATIONS =======================");
        System.out.printf("%-8s | %-10s | %-9s | %-11s | %-8s | %-5s | %-8s%n",
                "Rate", "Base(2hr)", "Extra/hr", "Weekend", "Rs/kWh", "Grace", "Idle/min");
        System.out.println("---------------------------------------------------------------------");
        for (TariffConfig tariffConfig : tariffConfigs) {
            System.out.printf("%-8s | Rs.%7.2f | Rs.%6.2f | Rs.%8.2f | Rs.%5.2f | %3dm  | Rs.%5.2f%n",
                    tariffConfig.getRateType(),
                    tariffConfig.getBaseFirst2Hrs(),
                    tariffConfig.getExtraPerHour(),
                    tariffConfig.getWeekendFlatRate(),
                    tariffConfig.getEvPerKwh(),
                    tariffConfig.getEvGraceMinutes(),
                    tariffConfig.getEvIdlePerMin());
        }
        System.out.println("---------------------------------------------------------------------");
        System.out.printf("Surge Threshold: %s%% | Surge Multiplier: %sx | Weekend Flat Enabled: %s%n",
                systemSettings.getOrDefault("surge_occupancy_threshold_pct", "80"),
                systemSettings.getOrDefault("surge_multiplier", "1.25"),
                systemSettings.getOrDefault("weekend_flat_enabled", "true"));
        System.out.println("=====================================================================");
    }

    public static void printMonthlyPasses(List<MonthlyPass> monthlyPasses) {
        System.out.println();
        System.out.println("========================= MONTHLY PASSES =========================");
        if (monthlyPasses.isEmpty()) {
            System.out.println("No monthly passes registered.");
        } else {
            LocalDate currentDate = LocalDate.now();
            for (MonthlyPass monthlyPass : monthlyPasses) {
                String passStatus = monthlyPass.isValidOn(currentDate)
                        ? "VALID"
                        : (monthlyPass.isActive() ? "EXPIRED/FUTURE" : "INACTIVE");
                System.out.printf("%-12s | %-20s | %s to %s | %s%n",
                        monthlyPass.getLicensePlate(),
                        monthlyPass.getHolderName(),
                        monthlyPass.getValidFrom(),
                        monthlyPass.getValidUntil(),
                        passStatus);
            }
        }
        System.out.println("==================================================================");
    }

    public static void printDailyRevenue(DailyRevenueReport revenueReport) {
        System.out.println();
        System.out.printf("================== DAILY REVENUE REPORT (%s) ==================%n",
                revenueReport.reportDate());
        System.out.printf("Completed Check-Outs : %d  (Monthly Pass Stays: %d)%n",
                revenueReport.totalCheckOuts(), revenueReport.passHolderCheckOuts());
        System.out.println("---------------------------------------------------------------------");
        System.out.printf("Parking Fees         : Rs. %.2f%n", revenueReport.parkingRevenue());
        System.out.printf("EV Energy Fees       : Rs. %.2f%n", revenueReport.evEnergyRevenue());
        System.out.printf("EV Idle Fees         : Rs. %.2f%n", revenueReport.evIdleRevenue());
        System.out.println("---------------------------------------------------------------------");
        System.out.printf("GRAND TOTAL          : Rs. %.2f%n", revenueReport.grandTotal());
        System.out.println("---------------------------------------------------------------------");
        System.out.printf("By Method -> CASH: Rs. %.2f | CARD: Rs. %.2f | UPI: Rs. %.2f%n",
                revenueReport.byPaymentMethod().getOrDefault(PaymentMethod.CASH, BigDecimal.ZERO),
                revenueReport.byPaymentMethod().getOrDefault(PaymentMethod.CARD, BigDecimal.ZERO),
                revenueReport.byPaymentMethod().getOrDefault(PaymentMethod.UPI, BigDecimal.ZERO));
        System.out.println("=====================================================================");
    }

    public static void printEvUsage(EvUsageReport usageReport) {
        System.out.println();
        System.out.printf("=================== EV CHARGING REPORT (%s) ===================%n",
                usageReport.reportDate());
        System.out.printf("Total Sessions Started : %d  (Currently Charging: %d)%n",
                usageReport.totalSessions(), usageReport.activeChargingNow());
        System.out.printf("Waitlist Promotions    : %d%n", usageReport.totalWaitlistPromotions());
        System.out.printf("Total Energy Delivered : %.2f kWh  (Revenue: Rs. %.2f)%n",
                usageReport.totalKwhDelivered(), usageReport.totalEnergyRevenue());
        System.out.printf("Idle Minutes Billed    : %d mins   (Revenue: Rs. %.2f)%n",
                usageReport.totalIdleMinutesBilled(), usageReport.totalIdleRevenue());
        System.out.println("=====================================================================");
    }

    public static void printSpotUtilization(List<SpotTypeUtilization> utilizationRows) {
        System.out.println();
        System.out.println("==================== LIVE SPOT UTILIZATION ====================");
        System.out.printf("%-12s | %-5s | %-5s | %-5s | %-5s | %-10s%n",
                "Spot Type", "Total", "Free", "Occ", "Maint", "Util %");
        System.out.println("---------------------------------------------------------------");
        for (SpotTypeUtilization utilizationRow : utilizationRows) {
            System.out.printf("%-12s | %5d | %5d | %5d | %5d | %8.1f%%%n",
                    utilizationRow.spotType(),
                    utilizationRow.total(),
                    utilizationRow.available(),
                    utilizationRow.occupied(),
                    utilizationRow.maintenance(),
                    utilizationRow.occupancyPercent());
        }
        System.out.println("===============================================================");
    }
}
