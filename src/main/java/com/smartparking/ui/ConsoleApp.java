package com.smartparking.ui;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.AuthenticationException;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.User;
import com.smartparking.model.enums.UserRole;
import com.smartparking.service.AuthService;
import com.smartparking.util.ConsoleInput;

public class ConsoleApp {

    private final ConsoleInput consoleInput;
    private final AuthService authService;
    private final AdminMenu adminMenu;
    private final OperatorMenu operatorMenu;

    public ConsoleApp(
            ConsoleInput consoleInput,
            AuthService authService,
            AdminMenu adminMenu,
            OperatorMenu operatorMenu
    ) {
        this.consoleInput = consoleInput;
        this.authService = authService;
        this.adminMenu = adminMenu;
        this.operatorMenu = operatorMenu;
    }

    public void run() {
        System.out.println("====================================================");
        System.out.println("   SMART PARKING LOT & EV CHARGING MANAGEMENT");
        System.out.println("====================================================");

        try {
            DatabaseConnection.verifyConnection();
            System.out.println("Database connection verified.");
        } catch (DatabaseException databaseException) {
            System.out.println("Startup failed: " + databaseException.getMessage());
            System.out.println("Verify MySQL is running, schema.sql is applied, and db.properties is configured.");
            return;
        }

        boolean isRunning = true;
        while (isRunning) {
            System.out.println();
            System.out.println("=== MAIN ENTRY ===");
            System.out.println("1. Login (Admin / Operator)");
            System.out.println("0. Exit");

            int selectedOption = consoleInput.readIntInRange("Select option: ", 0, 1);
            if (selectedOption == 0) {
                System.out.println("Goodbye!");
                isRunning = false;
            } else {
                handleLogin();
            }
        }
    }

    private void handleLogin() {
        String username = consoleInput.readNonEmptyString("Username: ");
        String password = consoleInput.readNonEmptyPassword("Password: ");

        try {
            User authenticatedUser = authService.login(username, password);
            System.out.printf(
                    "-> Login successful! Welcome %s [Role: %s]%n",
                    authenticatedUser.getUsername(),
                    authenticatedUser.getRole()
            );
            if (authenticatedUser.getRole() == UserRole.ADMIN) {
                adminMenu.show(authenticatedUser);
            } else {
                operatorMenu.show(authenticatedUser);
            }
        } catch (AuthenticationException authenticationException) {
            System.out.println("Login failed: " + authenticationException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error during login: " + databaseException.getMessage());
        }
    }
}
