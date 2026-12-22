package com.smartparking.ui;

import com.smartparking.model.User;
import com.smartparking.util.ConsoleInput;

public class OperatorMenu {

    private final ConsoleInput consoleInput;
    private final ParkingMenuActions parkingMenuActions;

    public OperatorMenu(ConsoleInput consoleInput, ParkingMenuActions parkingMenuActions) {
        this.consoleInput = consoleInput;
        this.parkingMenuActions = parkingMenuActions;
    }

    public void show(User currentUser) {
        boolean isRunning = true;
        while (isRunning) {
            System.out.println();
            System.out.printf("=== OPERATOR MENU (%s) ===%n", currentUser.getFullName());
            System.out.println("1. Vehicle Entry (Check-In)");
            System.out.println("2. Vehicle Exit & Billing (Check-Out)");
            System.out.println("3. View Active Tickets");
            System.out.println("4. View Live Floor & Spot Map");
            System.out.println("0. Logout");

            int selectedOption = consoleInput.readIntInRange("Select option: ", 0, 4);
            switch (selectedOption) {
                case 1 -> parkingMenuActions.handleCheckIn(currentUser);
                case 2 -> parkingMenuActions.handleCheckOut(currentUser);
                case 3 -> parkingMenuActions.handleViewActiveTickets();
                case 4 -> parkingMenuActions.handleViewMap();
                case 0 -> {
                    System.out.println("Logged out.");
                    isRunning = false;
                }
            }
        }
    }
}
