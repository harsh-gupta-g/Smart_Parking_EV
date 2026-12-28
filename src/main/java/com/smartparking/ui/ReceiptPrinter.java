package com.smartparking.ui;

import com.smartparking.model.BillBreakdown;
import com.smartparking.model.CheckInResult;
import com.smartparking.model.CheckOutReceipt;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.enums.SpotType;

import java.time.format.DateTimeFormatter;
import java.util.List;

public final class ReceiptPrinter {

    private static final DateTimeFormatter TIMESTAMP_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ReceiptPrinter() {
    }

    public static void printCheckInTicket(CheckInResult checkInResult) {
        ParkingTicket ticket = checkInResult.ticket();
        ParkingSpot assignedSpot = checkInResult.spot();

        String spotDetails = assignedSpot.getSpotType() == SpotType.EV_CHARGING
                && assignedSpot.getChargerKw() != null
                ? String.format(
                        "%s (Floor %d - %.1f kW Charger)",
                        assignedSpot.getSpotCode(),
                        assignedSpot.getFloorNumber(),
                        assignedSpot.getChargerKw()
                )
                : String.format(
                        "%s (Floor %d - %s)",
                        assignedSpot.getSpotCode(),
                        assignedSpot.getFloorNumber(),
                        assignedSpot.getSpotType()
                );

        String rateSummary = checkInResult.overflowRateProtected()
                ? ticket.getBilledRateType() + " (Overflow Rate Protected)"
                : ticket.getBilledRateType().name();

        System.out.println("------------------------------------------------------");
        System.out.printf("TICKET ISSUED : %s  [Pass: %s | Surge: %.2fx]%n",
                ticket.getTicketCode(),
                ticket.isPassApplied() ? "MONTHLY" : "NONE",
                ticket.getSurgeMultiplier());
        System.out.printf("LICENSE PLATE : %s (%s)%n", ticket.getLicensePlate(), ticket.getVehicleType());
        System.out.printf("ASSIGNED SPOT : %s%n", spotDetails);
        System.out.printf("BILLED RATE   : %s%n", rateSummary);
        System.out.printf("ENTRY TIME    : %s%n", ticket.getEntryTime().format(TIMESTAMP_FORMATTER));
        System.out.println("------------------------------------------------------");
    }

    public static void printBillPreview(BillBreakdown billBreakdown) {
        ParkingTicket ticket = billBreakdown.ticket();
        long elapsedHours = billBreakdown.durationMinutes() / 60;
        long remainingMinutes = billBreakdown.durationMinutes() % 60;

        System.out.println("------------------ BILLING SUMMARY ------------------");
        System.out.printf("Ticket Code    : %s  [Monthly Pass: %s]%n",
                ticket.getTicketCode(), ticket.isPassApplied() ? "YES (Fee Waived)" : "NO");
        System.out.printf("License Plate  : %s (%s -> Billed: %s)%n",
                ticket.getLicensePlate(), ticket.getVehicleType(), ticket.getBilledRateType());
        System.out.printf("Spot           : %s (Floor %d)%n", ticket.getSpotCode(), ticket.getFloorNumber());
        System.out.printf("Entry Time     : %s%n", ticket.getEntryTime().format(TIMESTAMP_FORMATTER));
        System.out.printf("Exit Time      : %s%n", billBreakdown.exitTime().format(TIMESTAMP_FORMATTER));
        System.out.printf("Duration       : %d hrs %d mins (Billed: %d hrs%s)%n",
                elapsedHours,
                remainingMinutes,
                billBreakdown.billableHours(),
                billBreakdown.weekendFlatApplied() ? ", Weekend Flat" : "");
        System.out.printf("Surge Applied  : %.2fx%n", ticket.getSurgeMultiplier());
        System.out.printf("Parking Fee    : Rs. %.2f%n", billBreakdown.parkingFee());
        System.out.printf("EV Energy Fee  : Rs. %.2f%n", billBreakdown.chargingFee());
        System.out.printf("EV Idle Fee    : Rs. %.2f%n", billBreakdown.idleFee());
        System.out.println("-----------------------------------------------------");
        System.out.printf("TOTAL PAYABLE  : Rs. %.2f%n", billBreakdown.totalAmount());
        System.out.println("-----------------------------------------------------");
    }

    public static void printCheckOutReceipt(CheckOutReceipt receipt) {
        BillBreakdown billBreakdown = receipt.bill();
        ParkingTicket ticket = billBreakdown.ticket();
        long elapsedHours = billBreakdown.durationMinutes() / 60;
        long remainingMinutes = billBreakdown.durationMinutes() % 60;

        System.out.println();
        System.out.println("================ PARKING & EV RECEIPT ================");
        System.out.printf("Ticket Code    : %s  [Monthly Pass: %s]%n",
                ticket.getTicketCode(), ticket.isPassApplied() ? "YES" : "NO");
        System.out.printf("License Plate  : %s (%s -> Billed: %s)%n",
                ticket.getLicensePlate(), ticket.getVehicleType(), ticket.getBilledRateType());
        System.out.printf("Spot           : %s%n", ticket.getSpotCode());
        System.out.printf("Duration       : %d hrs %d mins (Billed: %d hrs)%n",
                elapsedHours, remainingMinutes, billBreakdown.billableHours());
        System.out.printf("Parking Fee    : Rs. %.2f%n", billBreakdown.parkingFee());
        System.out.printf("EV Energy Fee  : Rs. %.2f%n", billBreakdown.chargingFee());
        System.out.printf("EV Idle Fee    : Rs. %.2f%n", billBreakdown.idleFee());
        System.out.println("------------------------------------------------------");
        System.out.printf("TOTAL PAID     : Rs. %.2f  [Method: %s]%n",
                receipt.payment().getTotalAmount(), receipt.payment().getPaymentMethod());
        System.out.printf("Paid At        : %s%n", receipt.payment().getPaidAt().format(TIMESTAMP_FORMATTER));
        System.out.println("======================================================");
    }

    public static void printActiveTickets(List<ParkingTicket> activeTickets) {
        System.out.println();
        System.out.println("==================== ACTIVE PARKING TICKETS ====================");
        if (activeTickets.isEmpty()) {
            System.out.println("No active vehicles currently parked.");
        } else {
            for (ParkingTicket ticket : activeTickets) {
                System.out.printf(
                        "%-18s | %-12s | %-7s | Spot: %-8s | Rate: %-7s | In: %s%n",
                        ticket.getTicketCode(),
                        ticket.getLicensePlate(),
                        ticket.getVehicleType(),
                        ticket.getSpotCode(),
                        ticket.getBilledRateType(),
                        ticket.getEntryTime().format(TIMESTAMP_FORMATTER)
                );
            }
        }
        System.out.println("================================================================");
    }
}
