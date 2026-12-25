package com.smartparking.repository;

import com.smartparking.model.ConsoleAlert;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface AlertRepository {

    List<ConsoleAlert> findIdleOverstayAlerts(int graceMinutes);

    Optional<ConsoleAlert> findReadyWaitlistAlert();

    Set<String> findChargingSpotCodes();

    Set<String> findIdleAlertSpotCodes(int graceMinutes);

    Set<String> findStagingSpotCodes();
}
