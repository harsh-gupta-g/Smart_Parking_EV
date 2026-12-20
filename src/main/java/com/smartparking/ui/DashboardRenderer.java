package com.smartparking.ui;

import com.smartparking.model.Floor;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.enums.SpotType;

import java.util.List;
import java.util.Map;

public final class DashboardRenderer {

    private DashboardRenderer() {
    }

    public static void printOccupancyMap(Map<Floor, List<ParkingSpot>> floorOccupancyMap) {
        System.out.println();
        System.out.println("==================== LIVE FLOOR & SPOT OCCUPANCY ====================");
        if (floorOccupancyMap.isEmpty()) {
            System.out.println("No floors configured yet.");
            System.out.println("=====================================================================");
            return;
        }

        int totalSpots = 0;
        int availableSpots = 0;
        int occupiedSpots = 0;
        int maintenanceSpots = 0;

        for (Map.Entry<Floor, List<ParkingSpot>> floorEntry : floorOccupancyMap.entrySet()) {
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

                rowBuilder.append(formatSpotBadge(parkingSpot)).append(" ");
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
        System.out.println("=====================================================================");
    }

    private static String formatSpotBadge(ParkingSpot parkingSpot) {
        String statusTag = switch (parkingSpot.getStatus()) {
            case AVAILABLE -> "FREE";
            case OCCUPIED -> "OCC";
            case MAINTENANCE -> "MAINT";
        };
        if (parkingSpot.getSpotType() == SpotType.EV_CHARGING && parkingSpot.getChargerKw() != null) {
            return String.format("[%s:%s:%.0fkW]", parkingSpot.getSpotCode(), statusTag, parkingSpot.getChargerKw());
        }
        return String.format("[%s:%s]", parkingSpot.getSpotCode(), statusTag);
    }
}
