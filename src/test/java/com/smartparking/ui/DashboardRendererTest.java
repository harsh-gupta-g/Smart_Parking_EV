package com.smartparking.ui;

import com.smartparking.model.CompactSpot;
import com.smartparking.model.ConsoleAlert;
import com.smartparking.model.DashboardSnapshot;
import com.smartparking.model.EVChargingSpot;
import com.smartparking.model.Floor;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.enums.AlertType;
import com.smartparking.model.enums.SpotStatus;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DashboardRendererTest {

    @Test
    void printDashboardShouldRenderChargingIdleStagingBadgesAndAlertBanner() {
        Floor firstFloor = new Floor(1L, 1, "Ground Floor", LocalDateTime.now());
        List<ParkingSpot> floorSpots = List.of(
                new CompactSpot(1L, 1L, 1, "F1-C01", SpotStatus.AVAILABLE),
                new CompactSpot(2L, 1L, 1, "F1-C03", SpotStatus.OCCUPIED),
                new EVChargingSpot(3L, 1L, 1, "F1-EV01", SpotStatus.OCCUPIED, new BigDecimal("50.00")),
                new EVChargingSpot(4L, 1L, 1, "F1-EV02", SpotStatus.OCCUPIED, new BigDecimal("7.00"))
        );

        Map<Floor, List<ParkingSpot>> floorMap = new LinkedHashMap<>();
        floorMap.put(firstFloor, floorSpots);

        List<ConsoleAlert> activeAlerts = List.of(
                new ConsoleAlert(
                        AlertType.EV_IDLE_OVERSTAY,
                        "[!]",
                        "F1-EV02 (MH12AB4567) idle 22m past grace",
                        "TKT-20261218-0001",
                        "F1-EV02",
                        null
                ),
                new ConsoleAlert(
                        AlertType.EV_WAITLIST_READY,
                        "[Q]",
                        "Move MH14XY9012 (F1-C03) -> F1-EV01",
                        "TKT-20261218-0002",
                        "F1-C03",
                        "F1-EV01"
                )
        );

        DashboardSnapshot dashboardSnapshot = new DashboardSnapshot(
                floorMap,
                Set.of("F1-EV01"),
                Set.of("F1-EV02"),
                Set.of("F1-C03"),
                activeAlerts
        );

        ByteArrayOutputStream capturedOutput = new ByteArrayOutputStream();
        PrintStream originalOutput = System.out;
        try {
            System.setOut(new PrintStream(capturedOutput));
            DashboardRenderer.printDashboard(dashboardSnapshot);
        } finally {
            System.setOut(originalOutput);
        }

        String renderedOutput = capturedOutput.toString();
        assertTrue(renderedOutput.contains("[F1-C01:FREE]"));
        assertTrue(renderedOutput.contains("[F1-C03:STAGING]"));
        assertTrue(renderedOutput.contains("[F1-EV01:CHG:50kW]"));
        assertTrue(renderedOutput.contains("[F1-EV02:IDLE-ALERT:7kW]"));
        assertTrue(renderedOutput.contains(
                "ALERTS: [!] F1-EV02 (MH12AB4567) idle 22m past grace  |  [Q] Move MH14XY9012 (F1-C03) -> F1-EV01"
        ));
    }
}
