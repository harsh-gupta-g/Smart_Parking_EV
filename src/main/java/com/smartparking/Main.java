package com.smartparking;

import com.smartparking.config.JdbcTransactionRunner;
import com.smartparking.config.TransactionRunner;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.FloorRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.UserRepository;
import com.smartparking.repository.jdbc.JdbcAuditLogRepository;
import com.smartparking.repository.jdbc.JdbcFloorRepository;
import com.smartparking.repository.jdbc.JdbcParkingSpotRepository;
import com.smartparking.repository.jdbc.JdbcUserRepository;
import com.smartparking.service.AuthService;
import com.smartparking.service.FacilityService;
import com.smartparking.ui.AdminMenu;
import com.smartparking.ui.ConsoleApp;
import com.smartparking.ui.OperatorMenu;
import com.smartparking.util.ConsoleInput;

import java.util.Scanner;

public class Main {

    public static void main(String[] arguments) {
        UserRepository userRepository = new JdbcUserRepository();
        FloorRepository floorRepository = new JdbcFloorRepository();
        ParkingSpotRepository spotRepository = new JdbcParkingSpotRepository();
        AuditLogRepository auditLogRepository = new JdbcAuditLogRepository();

        TransactionRunner transactionRunner = new JdbcTransactionRunner();
        AuthService authService = new AuthService(userRepository);
        FacilityService facilityService = new FacilityService(
                floorRepository,
                spotRepository,
                auditLogRepository,
                transactionRunner
        );

        try (Scanner scanner = new Scanner(System.in)) {
            ConsoleInput consoleInput = new ConsoleInput(scanner);
            AdminMenu adminMenu = new AdminMenu(consoleInput, facilityService);
            OperatorMenu operatorMenu = new OperatorMenu(consoleInput, facilityService);
            ConsoleApp consoleApp = new ConsoleApp(consoleInput, authService, adminMenu, operatorMenu);
            consoleApp.run();
        }
    }
}
