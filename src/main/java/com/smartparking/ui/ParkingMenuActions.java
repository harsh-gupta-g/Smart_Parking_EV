package com.smartparking.ui;

import com.smartparking.exception.DatabaseException;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.BillBreakdown;
import com.smartparking.model.CheckInResult;
import com.smartparking.model.CheckOutReceipt;
import com.smartparking.model.User;
import com.smartparking.model.enums.PaymentMethod;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.service.FacilityService;
import com.smartparking.service.ParkingService;
import com.smartparking.util.ConsoleInput;

public class ParkingMenuActions {

    private final ConsoleInput consoleInput;
    private final FacilityService facilityService;
    private final ParkingService parkingService;

    public ParkingMenuActions(
            ConsoleInput consoleInput,
            FacilityService facilityService,
            ParkingService parkingService
    ) {
        this.consoleInput = consoleInput;
        this.facilityService = facilityService;
        this.parkingService = parkingService;
    }

    public void handleViewMap() {
        try {
            DashboardRenderer.printOccupancyMap(facilityService.getFloorOccupancyMap());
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
                    chargingRequested
            );
            ReceiptPrinter.printCheckInTicket(checkInResult);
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
                    billPreview.exitTime()
            );
            ReceiptPrinter.printCheckOutReceipt(receipt);
        } catch (ValidationException | SpotOperationException businessException) {
            System.out.println("Check-Out error: " + businessException.getMessage());
        } catch (DatabaseException databaseException) {
            System.out.println("Database error: " + databaseException.getMessage());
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
