package com.smartparking.model;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record DashboardSnapshot(
        Map<Floor, List<ParkingSpot>> floorMap,
        Set<String> chargingSpotCodes,
        Set<String> idleAlertSpotCodes,
        Set<String> stagingSpotCodes,
        List<ConsoleAlert> alerts
) {
}

