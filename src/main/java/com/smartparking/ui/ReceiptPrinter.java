package com.smartparking.ui;

import com.smartparking.model.BillBreakdown;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.CheckInResult;
import com.smartparking.model.CheckOutReceipt;
import com.smartparking.model.EvStatusSummary;
import com.smartparking.model.EvWaitlistEntry;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.RelocationResult;
import com.smartparking.model.enums.SpotType;

import java.math.BigDecimal;
import java.time.Duration;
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
                : checkInResult.waitlistPosition() != null
                ? String.format("%s (Staging Spot - Floor %d)", assignedSpot.getSpotCode(), assignedSpot.getFloorNumber())
                : String.format(
                        "%s (Floor %d - %s)",
                        assignedSpot.getSpotCode(),
                        assignedSpot.getFloorNumber(),
                        assignedSpot.getSpotType()
                );

        String rateSummary = checkInResult.overflowRateProtected()
                ? ticket.getBilledRateType() + " (Rate Protected)"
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
        if (checkInResult.evSession() != null) {
            System.out.printf("EV SESSION    : STARTED (Rate: Rs. %.2f / kWh)%n",
                    checkInResult.evSession().getRatePerKwh());
        }
        if (checkInResult.waitlistPosition() != null) {
            System.out.printf("EV WAITLIST   : ENROLLED (Queue Position #%d)%n", checkInResult.waitlistPosition());
        }
        System.out.println("------------------------------------------------------");
    }

    public static void printBillPreview(BillBreakdown billBreakdown) {
        ParkingTicket ticket = billBreakdown.ticket();
        long elapsedHours = billBreakdown.durationMinutes() / 60;
        long remainingMinutes = billBreakdown.durationMinutes() % 60;

        System.out.println("------------------ BILLING SUMMARY ------------------");
        System.out.printf("Ticket Code    : %s  [Monthly Pass: %s]%n",
                ticket.getTicketCode(), ticket.isPassApplied() ? "YES (Parking Waived)" : "NO");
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
        System.out.printf("EV Energy Used : %.2f kWh = Rs. %.2f%s%n",
                billBreakdown.evKwhUsed(),
                billBreakdown.chargingFee(),
                billBreakdown.hasOpenChargingSession() ? "  [STILL CHARGING - Auto-estimated]" : "");
        System.out.printf("EV Idle Fee    : Rs. %.2f%s%n",
                billBreakdown.idleFee(),
                billBreakdown.idleMinutesBilled() > 0
                        ? "  (" + billBreakdown.idleMinutesBilled() + " mins past grace)"
                        : "");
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
        System.out.printf("EV Energy Used : %.2f kWh = Rs. %.2f%n",
                billBreakdown.evKwhUsed(), billBreakdown.chargingFee());
        System.out.printf("EV Idle Fee    : Rs. %.2f%s%n",
                billBreakdown.idleFee(),
                billBreakdown.idleMinutesBilled() > 0
                        ? "  (" + billBreakdown.idleMinutesBilled() + " mins past grace)"
                        : "");
        System.out.println("------------------------------------------------------");
        System.out.printf("TOTAL PAID     : Rs. %.2f  [Method: %s]%n",
                receipt.payment().getTotalAmount(), receipt.payment().getPaymentMethod());
        System.out.printf("Paid At        : %s%n", receipt.payment().getPaidAt().format(TIMESTAMP_FORMATTER));
        System.out.println("======================================================");
        if (receipt.waitlistNotification() != null) {
            System.out.println("ALERT: " + receipt.waitlistNotification());
        }
    }

    public static void printEvStatus(EvStatusSummary statusSummary) {
        ParkingTicket ticket = statusSummary.ticket();
        System.out.println();
        System.out.println("------------------ EV CHARGING STATUS ------------------");
        System.out.printf("Ticket : %s | Plate: %s (%s)%n",
                ticket.getTicketCode(), ticket.getLicensePlate(), ticket.getVehicleType());
        System.out.printf("Spot   : %s (Type: %s, Floor %d)%n",
                ticket.getSpotCode(), ticket.getSpotType(), ticket.getFloorNumber());

        if (statusSummary.isCurrentlyCharging()) {
            ChargingSession activeSession = statusSummary.activeSession();
            long elapsedMinutes = Duration.between(activeSession.getStartTime(), statusSummary.evaluatedAt()).toMinutes();
            System.out.printf("State  : CHARGING (%.1f kW @ Rs. %.2f/kWh)%n",
                    activeSession.getChargerKw(), activeSession.getRatePerKwh());
            System.out.printf("Started: %s (%d mins elapsed)%n",
                    activeSession.getStartTime().format(TIMESTAMP_FORMATTER), elapsedMinutes);
            System.out.printf("Est kWh: %.2f kWh%n", statusSummary.estimatedCurrentKwh());
        } else if (statusSummary.latestStoppedSession() != null) {
            ChargingSession stoppedSession = statusSummary.latestStoppedSession();
            System.out.println("State  : STOPPED");
            System.out.printf("Last Session: %.2f kWh -> Rs. %.2f (Ended: %s)%n",
                    stoppedSession.getKwhConsumed(),
                    stoppedSession.getEnergyFee(),
                    stoppedSession.getEndTime().format(TIMESTAMP_FORMATTER));

            if (ticket.getSpotType() == SpotType.EV_CHARGING
                    && stoppedSession.getSpotId() == ticket.getSpotId()) {
                if (statusSummary.remainingGraceMinutes() > 0) {
                    System.out.printf("Grace Window: %d min(s) remaining (Total grace: %d mins)%n",
                            statusSummary.remainingGraceMinutes(), statusSummary.gracePeriodMinutes());
                } else if (statusSummary.currentIdleMinutesBilled() > 0) {
                    System.out.printf("IDLE ALERT  : %d min(s) past grace @ Rs. %.2f/min -> Rs. %.2f%n",
                            statusSummary.currentIdleMinutesBilled(),
                            statusSummary.idlePerMinuteRate(),
                            statusSummary.currentIdleFee());
                } else {
                    System.out.println("Grace Window: Grace period just ended (0 idle mins billed yet).");
                }
            }
        } else {
            System.out.println("State  : NO CHARGING SESSION STARTED YET");
        }

        if (!statusSummary.sessions().isEmpty()) {
            BigDecimal totalRecordedKwh = statusSummary.sessions().stream()
                    .map(ChargingSession::getKwhConsumed)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            System.out.printf("Total Recorded Sessions: %d | Recorded kWh: %.2f%n",
                    statusSummary.sessions().size(), totalRecordedKwh);
        }
        System.out.println("--------------------------------------------------------");
    }

    public static void printEvWaitlist(List<EvWaitlistEntry> waitlistEntries) {
        System.out.println();
        System.out.println("==================== FIFO EV CHARGING WAITLIST ====================");
        if (waitlistEntries.isEmpty()) {
            System.out.println("No EVs currently waiting in staging spots.");
        } else {
            int queuePosition = 1;
            for (EvWaitlistEntry entry : waitlistEntries) {
                System.out.printf(
                        "#%d | %-18s | %-12s | Staging: %-8s | Queued: %s%n",
                        queuePosition++,
                        entry.getTicketCode(),
                        entry.getLicensePlate(),
                        entry.getCurrentSpotCode(),
                        entry.getQueuedAt().format(TIMESTAMP_FORMATTER)
                );
            }
        }
        System.out.println("===================================================================");
    }

    public static void printRelocationResult(RelocationResult relocationResult) {
        System.out.println("------------------------------------------------------");
        System.out.printf("SPOT RELOCATED : %s -> %s (Floor %d)%n",
                relocationResult.fromSpotCode(),
                relocationResult.toSpot().getSpotCode(),
                relocationResult.toSpot().getFloorNumber());
        System.out.printf("TICKET         : %s (%s)%n",
                relocationResult.ticket().getTicketCode(),
                relocationResult.ticket().getLicensePlate());
        if (relocationResult.startedEvSession() != null) {
            System.out.printf("EV SESSION     : STARTED (%.1f kW @ Rs. %.2f/kWh)%n",
                    relocationResult.startedEvSession().getChargerKw(),
                    relocationResult.startedEvSession().getRatePerKwh());
        }
        if (relocationResult.accruedIdleMinutes() > 0) {
            System.out.printf("PRIOR IDLE FEE : %d mins = Rs. %.2f (Now stopped by relocating)%n",
                    relocationResult.accruedIdleMinutes(), relocationResult.accruedIdleFee());
        }
        System.out.println("------------------------------------------------------");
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
