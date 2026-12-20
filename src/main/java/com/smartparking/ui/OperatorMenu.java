package com.smartparking.ui;

import com.smartparking.exception.DatabaseException;
import com.smartparking.model.User;
import com.smartparking.service.FacilityService;
import com.smartparking.util.ConsoleInput;

public class OperatorMenu {

    private final ConsoleInput consoleInput;
    private final FacilityService facilityService;

    public OperatorMenu(ConsoleInput consoleInput, FacilityService facilityService) {
        this.consoleInput = consoleInput;
        this.facilityService = facilityService;
    }

    public void show(User currentUser) {
        boolean isRunning = true;
        while (isRunning) {
            System.out.println();
            System.out.printf("=== OPERATOR MENU (%s) ===%n", currentUser.getFullName());
            System.out.println("1. View Live Floor & Spot Map");
            System.out.println("0. Logout");

            int selectedOption = consoleInput.readIntInRange("Select option: ", 0, 1);
            switch (selectedOption) {
                case 1 -> handleViewMap();
                case 0 -> {
                    System.out.println("Logged out.");
                    isRunning = false;
                }
            }
        }
    }

    private void handleViewMap() {
        try {
            DashboardRenderer.printOccupancyMap(facilityService.getFloorOccupancyMap());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
        }
    }
}
