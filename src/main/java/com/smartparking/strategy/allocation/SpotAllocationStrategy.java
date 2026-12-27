package com.smartparking.strategy.allocation;

import com.smartparking.model.ParkingSpot;
import com.smartparking.model.Vehicle;
import com.smartparking.model.enums.RateType;

import java.util.List;
import java.util.Optional;

public interface SpotAllocationStrategy {

    Optional<ParkingSpot> findBestSpot(List<ParkingSpot> availableSpots, Vehicle vehicle);

    Optional<ParkingSpot> findBestStandardStagingSpot(List<ParkingSpot> availableSpots);

    Optional<ParkingSpot> findBestAvailableEvSpot(List<ParkingSpot> availableSpots);

    RateType resolveBilledRateType(Vehicle vehicle, ParkingSpot assignedSpot, boolean explicitUpgrade);
}
