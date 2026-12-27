package com.smartparking.ui;

import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.MonthlyPass;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.User;
import com.smartparking.model.enums.RateType;
import com.smartparking.service.AdminConfigService;
import com.smartparking.service.ReportService;
import com.smartparking.util.ConsoleInput;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public class AdminConfigMenuActions {

    private final ConsoleInput consoleInput;
    private final AdminConfigService adminConfigService;
    private final ReportService reportService;

    public AdminConfigMenuActions(
            ConsoleInput consoleInput,
            AdminConfigService adminConfigService,
            ReportService reportService
    ) {
        this.consoleInput = consoleInput;
        this.adminConfigService = adminConfigService;
        this.reportService = reportService;
    }

    public void handleMonthlyPassMenu(User currentUser) {
        boolean isManagingPasses = true;
        while (isManagingPasses) {
            try {
                AdminReportPrinter.printMonthlyPasses(adminConfigService.getAllMonthlyPasses());
                System.out.println("[1] Register / Renew Pass  [2] Deactivate Pass  [0] Back");
                int selectedAction = consoleInput.readIntInRange("Select Pass Action -> ", 0, 2);
                switch (selectedAction) {
                    case 1 -> {
                        String licensePlate = consoleInput.readNonEmptyString("License Plate : ");
                        String holderName = consoleInput.readNonEmptyString("Holder Name   : ");
                        LocalDate validFrom = consoleInput.readDateOrDefault(
                                "Valid From (YYYY-MM-DD, Enter for today): ", LocalDate.now()
                        );
                        LocalDate validUntil = consoleInput.readDateOrDefault(
                                "Valid Until (YYYY-MM-DD, Enter for +30 days): ", validFrom.plusDays(30)
                        );
                        MonthlyPass savedPass = adminConfigService.registerOrRenewPass(
                                currentUser.getUsername(), licensePlate, holderName, validFrom, validUntil
                        );
                        System.out.printf("-> Monthly pass active for %s (%s to %s).%n",
                                savedPass.getLicensePlate(), savedPass.getValidFrom(), savedPass.getValidUntil());
                    }
                    case 2 -> {
                        String licensePlate = consoleInput.readNonEmptyString("License Plate to deactivate : ");
                        adminConfigService.deactivatePass(currentUser.getUsername(), licensePlate);
                        System.out.println("-> Monthly pass deactivated.");
                    }
                    case 0 -> isManagingPasses = false;
                }
            } catch (ValidationException | SpotOperationException businessException) {
                System.out.println("Pass error: " + businessException.getMessage());
            } catch (DatabaseException databaseException) {
                System.out.println("Database error: " + databaseException.getMessage());
                isManagingPasses = false;
            }
        }
    }

    public void handleTariffAndSettingsMenu(User currentUser) {
        boolean isConfiguring = true;
        while (isConfiguring) {
            try {
                List<TariffConfig> tariffConfigs = adminConfigService.getAllTariffs();
                Map<String, String> systemSettings = adminConfigService.getAllSettings();
                AdminReportPrinter.printTariffsAndSettings(tariffConfigs, systemSettings);

                System.out.println("[1] Edit Tariff Rates  [2] Edit Surge & Weekend Settings  [0] Back");
                int selectedAction = consoleInput.readIntInRange("Select Config Action -> ", 0, 2);
                switch (selectedAction) {
                    case 1 -> editTariffRates(currentUser, tariffConfigs);
                    case 2 -> editOperationalSettings(currentUser, systemSettings);
                    case 0 -> isConfiguring = false;
                }
            } catch (ValidationException validationException) {
                System.out.println("Config error: " + validationException.getMessage());
            } catch (DatabaseException databaseException) {
                System.out.println("Database error: " + databaseException.getMessage());
                isConfiguring = false;
            }
        }
    }

    public void handleReportsMenu() {
        boolean isViewingReports = true;
        while (isViewingReports) {
            System.out.println();
            System.out.println("=== OPERATIONAL & FINANCIAL REPORTS ===");
            System.out.println("1. Daily Revenue Breakdown (Today or Specific Date)");
            System.out.println("2. EV Charging & Idle Report");
            System.out.println("3. Live Spot Utilization by Type");
            System.out.println("0. Back");

            int selectedReport = consoleInput.readIntInRange("Select Report -> ", 0, 3);
            try {
                switch (selectedReport) {
                    case 1 -> {
                        LocalDate reportDate = consoleInput.readDateOrDefault(
                                "Report Date (YYYY-MM-DD, Enter for today): ", LocalDate.now()
                        );
                        AdminReportPrinter.printDailyRevenue(reportService.getDailyRevenue(reportDate));
                    }
                    case 2 -> {
                        LocalDate reportDate = consoleInput.readDateOrDefault(
                                "Report Date (YYYY-MM-DD, Enter for today): ", LocalDate.now()
                        );
                        AdminReportPrinter.printEvUsage(reportService.getEvUsageReport(reportDate));
                    }
                    case 3 -> AdminReportPrinter.printSpotUtilization(reportService.getSpotUtilization());
                    case 0 -> isViewingReports = false;
                }
            } catch (DatabaseException databaseException) {
                System.out.println("Database error: " + databaseException.getMessage());
            }
        }
    }

    private void editTariffRates(User currentUser, List<TariffConfig> tariffConfigs) throws ValidationException {
        System.out.println("Select Category: [1] BIKE  [2] COMPACT  [3] LARGE  [4] EV_BAY");
        int categoryChoice = consoleInput.readIntInRange("Category -> ", 1, 4);
        RateType rateType = switch (categoryChoice) {
            case 1 -> RateType.BIKE;
            case 2 -> RateType.COMPACT;
            case 3 -> RateType.LARGE;
            default -> RateType.EV_BAY;
        };

        TariffConfig currentTariff = tariffConfigs.stream()
                .filter(tariffConfig -> tariffConfig.getRateType() == rateType)
                .findFirst()
                .orElseThrow();

        System.out.println("(Press Enter to keep current value shown in brackets)");
        BigDecimal baseFirst2Hours = consoleInput.readNonNegativeDecimalOrDefault(
                String.format("Base First 2 Hrs [%.2f]: ", currentTariff.getBaseFirst2Hrs()),
                currentTariff.getBaseFirst2Hrs()
        );
        BigDecimal extraPerHour = consoleInput.readNonNegativeDecimalOrDefault(
                String.format("Extra Per Hour   [%.2f]: ", currentTariff.getExtraPerHour()),
                currentTariff.getExtraPerHour()
        );
        BigDecimal weekendFlatRate = consoleInput.readNonNegativeDecimalOrDefault(
                String.format("Weekend Flat     [%.2f]: ", currentTariff.getWeekendFlatRate()),
                currentTariff.getWeekendFlatRate()
        );

        BigDecimal evPerKwh = currentTariff.getEvPerKwh();
        int evGraceMinutes = currentTariff.getEvGraceMinutes();
        BigDecimal evIdlePerMinute = currentTariff.getEvIdlePerMin();
        if (rateType == RateType.EV_BAY) {
            evPerKwh = consoleInput.readNonNegativeDecimalOrDefault(
                    String.format("EV Rate per kWh  [%.2f]: ", currentTariff.getEvPerKwh()),
                    currentTariff.getEvPerKwh()
            );
            evGraceMinutes = consoleInput.readIntInRangeOrDefault(
                    String.format("EV Grace Minutes [%d]: ", currentTariff.getEvGraceMinutes()),
                    0, 120, currentTariff.getEvGraceMinutes()
            );
            evIdlePerMinute = consoleInput.readNonNegativeDecimalOrDefault(
                    String.format("EV Idle per Min  [%.2f]: ", currentTariff.getEvIdlePerMin()),
                    currentTariff.getEvIdlePerMin()
            );
        }

        adminConfigService.updateTariffRates(
                currentUser.getUsername(),
                rateType,
                baseFirst2Hours,
                extraPerHour,
                weekendFlatRate,
                evPerKwh,
                evGraceMinutes,
                evIdlePerMinute
        );
        System.out.println("-> Tariff updated for " + rateType + ".");
    }

    private void editOperationalSettings(User currentUser, Map<String, String> systemSettings)
            throws ValidationException {
        int currentThreshold = Integer.parseInt(
                systemSettings.getOrDefault("surge_occupancy_threshold_pct", "80")
        );
        BigDecimal currentMultiplier = new BigDecimal(
                systemSettings.getOrDefault("surge_multiplier", "1.25")
        );

        int surgeThresholdPercent = consoleInput.readIntInRangeOrDefault(
                String.format("Surge Occupancy Threshold %% [%d]: ", currentThreshold),
                1, 100, currentThreshold
        );
        BigDecimal surgeMultiplier = consoleInput.readNonNegativeDecimalOrDefault(
                String.format("Surge Multiplier (e.g. 1.25) [%.2f]: ", currentMultiplier),
                currentMultiplier
        );
        boolean weekendFlatEnabled = consoleInput.readYesNo("Enable Weekend Flat Pricing? (Y/N): ");

        adminConfigService.updateOperationalSettings(
                currentUser.getUsername(), surgeThresholdPercent, surgeMultiplier, weekendFlatEnabled
        );
        System.out.println("-> Facility surge & weekend settings updated.");
    }
}
