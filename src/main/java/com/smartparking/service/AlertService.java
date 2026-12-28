package com.smartparking.service;

import com.smartparking.model.ConsoleAlert;
import com.smartparking.model.DashboardSnapshot;
import com.smartparking.model.Floor;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.TariffConfig;
import com.smartparking.repository.AlertRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class AlertService {

    private final AlertRepository alertRepository;
    private final FacilityService facilityService;
    private final ChargingService chargingService;

    public AlertService(
            AlertRepository alertRepository,
            FacilityService facilityService,
            ChargingService chargingService
    ) {
        this.alertRepository = Objects.requireNonNull(alertRepository);
        this.facilityService = Objects.requireNonNull(facilityService);
        this.chargingService = Objects.requireNonNull(chargingService);
    }

    public List<ConsoleAlert> getActiveAlerts() {
        TariffConfig evTariffConfig = chargingService.getEvTariff();
        List<ConsoleAlert> activeAlerts = new ArrayList<>(
                alertRepository.findIdleOverstayAlerts(evTariffConfig.getEvGraceMinutes())
        );
        alertRepository.findReadyWaitlistAlert().ifPresent(activeAlerts::add);
        return activeAlerts;
    }

    public DashboardSnapshot getDashboardSnapshot() {
        TariffConfig evTariffConfig = chargingService.getEvTariff();
        int graceMinutes = evTariffConfig.getEvGraceMinutes();

        Map<Floor, List<ParkingSpot>> floorMap = facilityService.getFloorOccupancyMap();
        Set<String> chargingSpotCodes = alertRepository.findChargingSpotCodes();
        Set<String> idleAlertSpotCodes = alertRepository.findIdleAlertSpotCodes(graceMinutes);
        Set<String> stagingSpotCodes = alertRepository.findStagingSpotCodes();

        List<ConsoleAlert> activeAlerts = new ArrayList<>(alertRepository.findIdleOverstayAlerts(graceMinutes));
        alertRepository.findReadyWaitlistAlert().ifPresent(activeAlerts::add);

        return new DashboardSnapshot(
                floorMap,
                chargingSpotCodes,
                idleAlertSpotCodes,
                stagingSpotCodes,
                activeAlerts
        );
    }
}
