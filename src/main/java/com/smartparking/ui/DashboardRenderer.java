package com.smartparking.ui;

import com.smartparking.model.ConsoleAlert;
import com.smartparking.model.DashboardSnapshot;
import com.smartparking.model.Floor;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;

import java.util.List;
import java.util.Map;

public final class DashboardRenderer {

    private DashboardRenderer() {
    }

    public static void printDashboard(DashboardSnapshot dashboardSnapshot) {
        Map<Floor, List<ParkingSpot>> floorMap = dashboardSnapshot.floorMap();
        System.out.println();
        System.out.println("==================== LIVE FLOOR & SPOT OCCUPANCY ====================");
        if (floorMap.isEmpty()) {
            System.out.println("No floors configured yet.");
            System.out.println("=====================================================================");
            return;
        }

        int totalSpots = 0;
        int availableSpots = 0;
        int occupiedSpots = 0;
        int maintenanceSpots = 0;

        for (Map.Entry<Floor, List<ParkingSpot>> floorEntry : floorMap.entrySet()) {
            Floor floor = floorEntry.getKey();
            List<ParkingSpot> floorSpots = floorEntry.getValue();

            System.out.printf("Floor %d (%s):%n", floor.getFloorNumber(), floor.getName());
            if (floorSpots.isEmpty()) {
                System.out.println("  (no spots configured)");
                continue;
            }

            StringBuilder rowBuilder = new StringBuilder("  ");
            int columnCount = 0;
            for (ParkingSpot parkingSpot : floorSpots) {
                totalSpots++;
                switch (parkingSpot.getStatus()) {
                    case AVAILABLE -> availableSpots++;
                    case OCCUPIED -> occupiedSpots++;
                    case MAINTENANCE -> maintenanceSpots++;
                }

                rowBuilder.append(formatSpotBadge(parkingSpot, dashboardSnapshot)).append(" ");
                columnCount++;
                if (columnCount % 4 == 0) {
                    System.out.println(rowBuilder);
                    rowBuilder = new StringBuilder("  ");
                }
            }
            if (columnCount % 4 != 0) {
                System.out.println(rowBuilder);
            }
        }

        System.out.println("---------------------------------------------------------------------");
        System.out.printf(
                "Summary -> Total: %d | FREE: %d | OCCUPIED: %d | MAINTENANCE: %d%n",
                totalSpots, availableSpots, occupiedSpots, maintenanceSpots
        );
        printAlertBanner(dashboardSnapshot.alerts());
        System.out.println("=====================================================================");
    }

    public static void printAlertBanner(List<ConsoleAlert> activeAlerts) {
        if (activeAlerts == null || activeAlerts.isEmpty()) {
            return;
        }
        String joinedAlerts = activeAlerts.stream()
                .map(alert -> alert.codeTag() + " " + alert.message())
                .reduce((firstAlert, secondAlert) -> firstAlert + "  |  " + secondAlert)
                .orElse("");
        System.out.println("---------------------------------------------------------------------");
        System.out.println("ALERTS: " + joinedAlerts);
    }

    private static String formatSpotBadge(ParkingSpot parkingSpot, DashboardSnapshot dashboardSnapshot) {
        String spotCode = parkingSpot.getSpotCode();
        String statusTag;
        if (parkingSpot.getStatus() == SpotStatus.OCCUPIED) {
            if (dashboardSnapshot.idleAlertSpotCodes().contains(spotCode)) {
                statusTag = "IDLE-ALERT";
            } else if (dashboardSnapshot.chargingSpotCodes().contains(spotCode)) {
                statusTag = "CHG";
            } else if (dashboardSnapshot.stagingSpotCodes().contains(spotCode)) {
                statusTag = "STAGING";
            } else {
                statusTag = "OCC";
            }
        } else if (parkingSpot.getStatus() == SpotStatus.MAINTENANCE) {
            statusTag = "MAINT";
        } else {
            statusTag = "FREE";
        }

        if (parkingSpot.getSpotType() == SpotType.EV_CHARGING && parkingSpot.getChargerKw() != null) {
            return String.format("[%s:%s:%.0fkW]", spotCode, statusTag, parkingSpot.getChargerKw());
        }
        return String.format("[%s:%s]", spotCode, statusTag);
    }
}
