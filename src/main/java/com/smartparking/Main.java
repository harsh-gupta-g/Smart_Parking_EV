package com.smartparking;

import com.smartparking.config.JdbcTransactionRunner;
import com.smartparking.config.TransactionRunner;
import com.smartparking.repository.AlertRepository;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.ChargingSessionRepository;
import com.smartparking.repository.EvWaitlistRepository;
import com.smartparking.repository.FloorRepository;
import com.smartparking.repository.MonthlyPassRepository;
import com.smartparking.repository.ParkingSpotRepository;
import com.smartparking.repository.ParkingTicketRepository;
import com.smartparking.repository.PaymentRepository;
import com.smartparking.repository.ReportRepository;
import com.smartparking.repository.TariffRepository;
import com.smartparking.repository.TicketSegmentRepository;
import com.smartparking.repository.UserRepository;
import com.smartparking.repository.VehicleRepository;
import com.smartparking.repository.jdbc.JdbcAlertRepository;
import com.smartparking.repository.jdbc.JdbcAuditLogRepository;
import com.smartparking.repository.jdbc.JdbcChargingSessionRepository;
import com.smartparking.repository.jdbc.JdbcEvWaitlistRepository;
import com.smartparking.repository.jdbc.JdbcFloorRepository;
import com.smartparking.repository.jdbc.JdbcMonthlyPassRepository;
import com.smartparking.repository.jdbc.JdbcParkingSpotRepository;
import com.smartparking.repository.jdbc.JdbcParkingTicketRepository;
import com.smartparking.repository.jdbc.JdbcPaymentRepository;
import com.smartparking.repository.jdbc.JdbcReportRepository;
import com.smartparking.repository.jdbc.JdbcTariffRepository;
import com.smartparking.repository.jdbc.JdbcTicketSegmentRepository;
import com.smartparking.repository.jdbc.JdbcUserRepository;
import com.smartparking.repository.jdbc.JdbcVehicleRepository;
import com.smartparking.service.AdminConfigService;
import com.smartparking.service.AlertService;
import com.smartparking.service.AuthService;
import com.smartparking.service.ChargingService;
import com.smartparking.service.EvWaitlistService;
import com.smartparking.service.FacilityService;
import com.smartparking.service.ParkingService;
import com.smartparking.service.ReportService;
import com.smartparking.strategy.allocation.NearestSpotAllocationStrategy;
import com.smartparking.strategy.allocation.SpotAllocationStrategy;
import com.smartparking.ui.AdminConfigMenuActions;
import com.smartparking.ui.AdminMenu;
import com.smartparking.ui.ConsoleApp;
import com.smartparking.ui.OperatorMenu;
import com.smartparking.ui.ParkingMenuActions;
import com.smartparking.util.ConsoleInput;

import java.util.Scanner;

public class Main {

    public static void main(String[] arguments) {
        UserRepository userRepository = new JdbcUserRepository();
        FloorRepository floorRepository = new JdbcFloorRepository();
        ParkingSpotRepository spotRepository = new JdbcParkingSpotRepository();
        AuditLogRepository auditLogRepository = new JdbcAuditLogRepository();
        VehicleRepository vehicleRepository = new JdbcVehicleRepository();
        ParkingTicketRepository ticketRepository = new JdbcParkingTicketRepository();
        TariffRepository tariffRepository = new JdbcTariffRepository();
        MonthlyPassRepository monthlyPassRepository = new JdbcMonthlyPassRepository();
        PaymentRepository paymentRepository = new JdbcPaymentRepository();
        ChargingSessionRepository chargingSessionRepository = new JdbcChargingSessionRepository();
        EvWaitlistRepository waitlistRepository = new JdbcEvWaitlistRepository();
        TicketSegmentRepository ticketSegmentRepository = new JdbcTicketSegmentRepository();
        AlertRepository alertRepository = new JdbcAlertRepository();
        ReportRepository reportRepository = new JdbcReportRepository();

        SpotAllocationStrategy allocationStrategy = new NearestSpotAllocationStrategy();

        TransactionRunner transactionRunner = new JdbcTransactionRunner();
        AuthService authService = new AuthService(userRepository);
        FacilityService facilityService = new FacilityService(
                floorRepository,
                spotRepository,
                auditLogRepository,
                transactionRunner
        );
        ChargingService chargingService = new ChargingService(
                ticketRepository,
                spotRepository,
                chargingSessionRepository,
                tariffRepository,
                auditLogRepository,
                transactionRunner
        );
        ParkingService parkingService = new ParkingService(
                vehicleRepository,
                spotRepository,
                ticketRepository,
                tariffRepository,
                monthlyPassRepository,
                paymentRepository,
                chargingSessionRepository,
                waitlistRepository,
                ticketSegmentRepository,
                auditLogRepository,
                chargingService,
                allocationStrategy,
                transactionRunner
        );
        EvWaitlistService waitlistService = new EvWaitlistService(
                waitlistRepository,
                ticketRepository,
                spotRepository,
                chargingSessionRepository,
                ticketSegmentRepository,
                tariffRepository,
                auditLogRepository,
                chargingService,
                allocationStrategy,
                transactionRunner
        );
        AlertService alertService = new AlertService(alertRepository, facilityService, chargingService);
        AdminConfigService adminConfigService = new AdminConfigService(
                tariffRepository, monthlyPassRepository, auditLogRepository, transactionRunner
        );
        ReportService reportService = new ReportService(reportRepository);

        try (Scanner scanner = new Scanner(System.in)) {
            ConsoleInput consoleInput = new ConsoleInput(scanner);
            ParkingMenuActions parkingMenuActions = new ParkingMenuActions(
                    consoleInput, parkingService, chargingService, waitlistService, alertService
            );
            AdminConfigMenuActions adminConfigMenuActions = new AdminConfigMenuActions(
                    consoleInput, adminConfigService, reportService
            );
            AdminMenu adminMenu = new AdminMenu(
                    consoleInput, facilityService, parkingMenuActions, adminConfigMenuActions
            );
            OperatorMenu operatorMenu = new OperatorMenu(consoleInput, parkingMenuActions);
            ConsoleApp consoleApp = new ConsoleApp(consoleInput, authService, adminMenu, operatorMenu);
            consoleApp.run();
        }
    }
}
