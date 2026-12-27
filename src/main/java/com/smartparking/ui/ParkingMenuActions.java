package com.smartparking.ui;

import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.EvBaysBusyException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.BillBreakdown;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.CheckInResult;
import com.smartparking.model.CheckOutReceipt;
import com.smartparking.model.DashboardSnapshot;
import com.smartparking.model.EvStatusSummary;
import com.smartparking.model.RelocationResult;
import com.smartparking.model.User;
import com.smartparking.model.enums.AlertType;
import com.smartparking.model.enums.PaymentMethod;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.service.AlertService;
import com.smartparking.service.ChargingService;
import com.smartparking.service.EvWaitlistService;
import com.smartparking.service.ParkingService;
import com.smartparking.util.ConsoleInput;

import java.math.BigDecimal;

public class ParkingMenuActions {

    private final ConsoleInput consoleInput;
    private final ParkingService parkingService;
    private final ChargingService chargingService;
    private final EvWaitlistService waitlistService;
    private final AlertService alertService;

    public ParkingMenuActions(
            ConsoleInput consoleInput,
            ParkingService parkingService,
            ChargingService chargingService,
            EvWaitlistService waitlistService,
            AlertService alertService
    ) {
        this.consoleInput = consoleInput;
        this.parkingService = parkingService;
        this.chargingService = chargingService;
        this.waitlistService = waitlistService;
        this.alertService = alertService;
    }

    public void printHeaderAlerts() {
        try {
            DashboardRenderer.printAlertBanner(alertService.getActiveAlerts());
        } catch (DatabaseException databaseException) {
            System.out.println("Alert check skipped: " + databaseException.getMessage());
        }
    }

    public void handleViewMap(User currentUser) {
        try {
            DashboardSnapshot dashboardSnapshot = alertService.getDashboardSnapshot();
            DashboardRenderer.printDashboard(dashboardSnapshot);

            boolean hasReadyTransfer = dashboardSnapshot.alerts().stream()
                    .anyMatch(alert -> alert.type() == AlertType.EV_WAITLIST_READY);
            if (hasReadyTransfer) {
                String userChoice = consoleInput.readLine(
                        "Press [R] to relocate queued EV now, or Enter to go back: "
                );
                if ("R".equalsIgnoreCase(userChoice)) {
                    RelocationResult relocationResult =
                            waitlistService.promoteNextWaitlistedToEvBay(currentUser.getUsername());
                    ReceiptPrinter.printRelocationResult(relocationResult);
                }
            }
        } catch (SpotOperationException businessException) {
            System.out.println("Relocation note: " + businessException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }

    public void handleCheckIn(User currentUser) {
        String licensePlate = consoleInput.readNonEmptyString("Enter License Plate : ");
        System.out.println("Select Vehicle Type : [1] BIKE  [2] CAR  [3] EV_CAR  [4] TRUCK");
        int vehicleTypeChoice = consoleInput.readIntInRange("Select Type -> ", 1, 4);
        VehicleType vehicleType = switch (vehicleTypeChoice) {
            case 1 -> VehicleType.BIKE;
            case 2 -> VehicleType.CAR;
            case 3 -> VehicleType.EV_CAR;
            default -> VehicleType.TRUCK;
        };

        boolean chargingRequested = false;
        if (vehicleType == VehicleType.EV_CAR) {
            chargingRequested = consoleInput.readYesNo("EV Charging Needed? (Y/N) -> ");
        }

        try {
            CheckInResult checkInResult = parkingService.checkIn(
                    currentUser.getUsername(),
                    currentUser.getId(),
                    licensePlate,
                    vehicleType,
                    chargingRequested,
                    false
            );
            ReceiptPrinter.printCheckInTicket(checkInResult);
        } catch (EvBaysBusyException evBaysBusyException) {
            System.out.printf("! All EV bays busy. Free standard spot %s available for staging.%n",
                    evBaysBusyException.getSuggestedStagingSpot().getSpotCode());
            if (!consoleInput.readYesNo("Park in staging spot & join EV Waitlist? (Y/N) -> ")) {
                System.out.println("Check-In cancelled by driver.");
                return;
            }
            try {
                CheckInResult stagedResult = parkingService.checkIn(
                        currentUser.getUsername(),
                        currentUser.getId(),
                        licensePlate,
                        vehicleType,
                        chargingRequested,
                        true
                );
                ReceiptPrinter.printCheckInTicket(stagedResult);
            } catch (ValidationException | SpotOperationException | EvBaysBusyException nestedException) {
                System.out.println("Check-In rejected: " + nestedException.getMessage());
            }
        } catch (ValidationException | SpotOperationException businessException) {
            System.out.println("Check-In rejected: " + businessException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }

    public void handleCheckOut(User currentUser) {
        String lookupKey = consoleInput.readNonEmptyString("Enter Ticket Code or License Plate : ");
        try {
            BillBreakdown billPreview = parkingService.previewBill(lookupKey);
            ReceiptPrinter.printBillPreview(billPreview);

            BigDecimal finalKwhOverride = null;
            if (billPreview.hasOpenChargingSession()) {
                finalKwhOverride = consoleInput.readOptionalNonNegativeDecimal(
                        "EV session is active. Enter meter kWh (or press Enter to auto-estimate) : "
                );
            }

            if (!consoleInput.readYesNo("Confirm payment and check-out? (Y/N) -> ")) {
                System.out.println("Check-out cancelled.");
                return;
            }

            System.out.println("Payment Method: [1] CASH  [2] CARD  [3] UPI");
            int methodChoice = consoleInput.readIntInRange("Select Method -> ", 1, 3);
            PaymentMethod paymentMethod = switch (methodChoice) {
                case 1 -> PaymentMethod.CASH;
                case 2 -> PaymentMethod.CARD;
                default -> PaymentMethod.UPI;
            };

            CheckOutReceipt receipt = parkingService.checkOut(
                    currentUser.getUsername(),
                    currentUser.getId(),
                    billPreview.ticket().getTicketCode(),
                    paymentMethod,
                    finalKwhOverride,
                    billPreview.exitTime()
            );
            ReceiptPrinter.printCheckOutReceipt(receipt);
        } catch (ValidationException | SpotOperationException businessException) {
            System.out.println("Check-Out error: " + businessException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }

    public void handleManageEvCharging(User currentUser) {
        String lookupKey = consoleInput.readNonEmptyString("Enter Ticket Code or License Plate : ");
        boolean isManaging = true;
        while (isManaging) {
            try {
                EvStatusSummary statusSummary = chargingService.getChargingStatus(lookupKey);
                ReceiptPrinter.printEvStatus(statusSummary);

                System.out.println("[1] Start Charging  [2] Stop Charging  [3] Refresh  [0] Back");
                int selectedAction = consoleInput.readIntInRange("Select EV Action -> ", 0, 3);
                switch (selectedAction) {
                    case 1 -> {
                        ChargingSession startedSession = chargingService.startCharging(
                                currentUser.getUsername(), statusSummary.ticket().getTicketCode()
                        );
                        System.out.printf("-> EV Charging STARTED on %s (%.1f kW).%n",
                                startedSession.getSpotCode(), startedSession.getChargerKw());
                    }
                    case 2 -> {
                        BigDecimal meterKwh = consoleInput.readOptionalNonNegativeDecimal(
                                "Enter meter kWh (or press Enter to auto-estimate from duration) : "
                        );
                        ChargingSession stoppedSession = chargingService.stopCharging(
                                currentUser.getUsername(), statusSummary.ticket().getTicketCode(), meterKwh
                        );
                        System.out.printf(
                                "-> EV Charging STOPPED. Energy: %.2f kWh = Rs. %.2f. %d-min grace period started.%n",
                                stoppedSession.getKwhConsumed(),
                                stoppedSession.getEnergyFee(),
                                statusSummary.gracePeriodMinutes()
                        );
                    }
                    case 3 -> {
                    }
                    case 0 -> isManaging = false;
                }
            } catch (ValidationException | SpotOperationException businessException) {
                System.out.println("EV Action error: " + businessException.getMessage());
                isManaging = false;
            } catch (DatabaseException databaseException) {
                System.out.println("Database error: " + databaseException.getMessage());
                isManaging = false;
            }
        }
    }

    public void handleManageWaitlistAndRelocation(User currentUser) {
        boolean isManaging = true;
        while (isManaging) {
            try {
                ReceiptPrinter.printEvWaitlist(waitlistService.getWaitingQueue());
                DashboardRenderer.printAlertBanner(alertService.getActiveAlerts());

                System.out.println("[1] Promote Next Queued EV -> Free EV Bay");
                System.out.println("[2] Relocate Charged EV -> Standard Spot (Stop Idle Fees)");
                System.out.println("[0] Back");
                int selectedAction = consoleInput.readIntInRange("Select Waitlist/Relocation Action -> ", 0, 2);
                switch (selectedAction) {
                    case 1 -> {
                        RelocationResult relocationResult =
                                waitlistService.promoteNextWaitlistedToEvBay(currentUser.getUsername());
                        ReceiptPrinter.printRelocationResult(relocationResult);
                    }
                    case 2 -> {
                        String lookupKey = consoleInput.readNonEmptyString(
                                "Enter Ticket Code or License Plate of Charged EV: "
                        );
                        RelocationResult relocationResult = waitlistService.relocateChargedEvToStandardSpot(
                                currentUser.getUsername(), lookupKey
                        );
                        ReceiptPrinter.printRelocationResult(relocationResult);
                    }
                    case 0 -> isManaging = false;
                }
            } catch (ValidationException | SpotOperationException businessException) {
                System.out.println("Relocation error: " + businessException.getMessage());
            } catch (DatabaseException databaseException) {
                System.out.println("Database error: " + databaseException.getMessage());
                isManaging = false;
            }
        }
    }

    public void handleViewActiveTickets() {
        try {
            ReceiptPrinter.printActiveTickets(parkingService.getActiveTickets());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }
}
