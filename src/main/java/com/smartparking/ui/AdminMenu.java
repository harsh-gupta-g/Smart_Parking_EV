package com.smartparking.ui;

import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.Floor;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.User;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.service.FacilityService;
import com.smartparking.util.ConsoleInput;

import java.math.BigDecimal;
import java.util.List;

public class AdminMenu {

    private final ConsoleInput consoleInput;
    private final FacilityService facilityService;
    private final ParkingMenuActions parkingMenuActions;
    private final AdminConfigMenuActions adminConfigMenuActions;

    public AdminMenu(
            ConsoleInput consoleInput,
            FacilityService facilityService,
            ParkingMenuActions parkingMenuActions,
            AdminConfigMenuActions adminConfigMenuActions
    ) {
        this.consoleInput = consoleInput;
        this.facilityService = facilityService;
        this.parkingMenuActions = parkingMenuActions;
        this.adminConfigMenuActions = adminConfigMenuActions;
    }

    public void show(User currentUser) {
        boolean isRunning = true;
        while (isRunning) {
            System.out.println();
            System.out.printf("=== ADMIN MENU (%s) ===%n", currentUser.getFullName());
            parkingMenuActions.printHeaderAlerts();
            System.out.println("1.  View Live Floor & Spot Map");
            System.out.println("2.  Vehicle Entry (Check-In)");
            System.out.println("3.  Vehicle Exit & Billing (Check-Out)");
            System.out.println("4.  Manage EV Charging (Start / Stop / Status)");
            System.out.println("5.  EV Waitlist & Spot Relocation");
            System.out.println("6.  View Active Tickets");
            System.out.println("7.  Add Parking Floor");
            System.out.println("8.  Add Parking Spot");
            System.out.println("9.  Toggle Spot Maintenance");
            System.out.println("10. Manage Monthly Passes");
            System.out.println("11. Configure Tariffs & Surge Pricing");
            System.out.println("12. Operational & Revenue Reports");
            System.out.println("13. View Recent Audit Logs");
            System.out.println("0.  Logout");

            int selectedOption = consoleInput.readIntInRange("Select option: ", 0, 13);
            switch (selectedOption) {
                case 1 -> parkingMenuActions.handleViewMap(currentUser);
                case 2 -> parkingMenuActions.handleCheckIn(currentUser);
                case 3 -> parkingMenuActions.handleCheckOut(currentUser);
                case 4 -> parkingMenuActions.handleManageEvCharging(currentUser);
                case 5 -> parkingMenuActions.handleManageWaitlistAndRelocation(currentUser);
                case 6 -> parkingMenuActions.handleViewActiveTickets();
                case 7 -> handleAddFloor(currentUser);
                case 8 -> handleAddSpot(currentUser);
                case 9 -> handleToggleMaintenance(currentUser);
                case 10 -> adminConfigMenuActions.handleMonthlyPassMenu(currentUser);
                case 11 -> adminConfigMenuActions.handleTariffAndSettingsMenu(currentUser);
                case 12 -> adminConfigMenuActions.handleReportsMenu();
                case 13 -> handleViewAuditLogs();
                case 0 -> {
                    System.out.println("Logged out.");
                    isRunning = false;
                }
            }
        }
    }

    private void handleAddFloor(User currentUser) {
        int floorNumber = consoleInput.readIntInRange("Enter Floor Number (1-50): ", 1, 50);
        String floorName = consoleInput.readNonEmptyString("Enter Floor Name (e.g., Mezzanine): ");
        try {
            Floor createdFloor = facilityService.addFloor(currentUser.getUsername(), floorNumber, floorName);
            System.out.printf(
                    "-> Floor %d (%s) added successfully.%n",
                    createdFloor.getFloorNumber(),
                    createdFloor.getName()
            );
        } catch (ValidationException | SpotOperationException businessException) {
            System.out.println("Error: " + businessException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }

    private void handleAddSpot(User currentUser) {
        List<Floor> existingFloors = facilityService.getAllFloors();
        if (existingFloors.isEmpty()) {
            System.out.println("No floors exist yet. Please add a floor first.");
            return;
        }
        System.out.print("Existing floors: ");
        for (Floor floor : existingFloors) {
            System.out.printf("[%d: %s] ", floor.getFloorNumber(), floor.getName());
        }
        System.out.println();

        int floorNumber = consoleInput.readIntInRange("Enter Floor Number: ", 1, 50);
        String spotCode = consoleInput.readNonEmptyString("Enter Spot Code (e.g., F1-C04): ");
        System.out.println("Spot Type: [1] BIKE  [2] COMPACT  [3] LARGE  [4] EV_CHARGING");
        int typeSelection = consoleInput.readIntInRange("Select Type: ", 1, 4);
        SpotType spotType = switch (typeSelection) {
            case 1 -> SpotType.BIKE;
            case 2 -> SpotType.COMPACT;
            case 3 -> SpotType.LARGE;
            default -> SpotType.EV_CHARGING;
        };

        BigDecimal chargerKw = null;
        if (spotType == SpotType.EV_CHARGING) {
            chargerKw = consoleInput.readPositiveDecimal("Enter Charger Power (kW, e.g., 7.0 or 50.0): ");
        }

        try {
            ParkingSpot createdSpot = facilityService.addSpot(
                    currentUser.getUsername(),
                    floorNumber,
                    spotCode,
                    spotType,
                    chargerKw
            );
            System.out.printf(
                    "-> Spot %s (%s) added to Floor %d.%n",
                    createdSpot.getSpotCode(),
                    createdSpot.getSpotType(),
                    createdSpot.getFloorNumber()
            );
        } catch (ValidationException | SpotOperationException businessException) {
            System.out.println("Error: " + businessException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }

    private void handleToggleMaintenance(User currentUser) {
        String spotCode = consoleInput.readNonEmptyString("Enter Spot Code to toggle (e.g., F2-C02): ");
        try {
            SpotStatus updatedStatus = facilityService.toggleMaintenance(currentUser.getUsername(), spotCode);
            System.out.printf("-> Spot %s status updated to %s.%n", spotCode.trim().toUpperCase(), updatedStatus);
        } catch (ValidationException | SpotOperationException businessException) {
            System.out.println("Error: " + businessException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }

    private void handleViewAuditLogs() {
        try {
            List<String> auditLogEntries = facilityService.getRecentAuditLogs(20);
            System.out.println();
            System.out.println("==================== RECENT AUDIT LOGS ====================");
            if (auditLogEntries.isEmpty()) {
                System.out.println("No audit log entries found.");
            } else {
                auditLogEntries.forEach(System.out::println);
            }
            System.out.println("===========================================================");
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }
}
