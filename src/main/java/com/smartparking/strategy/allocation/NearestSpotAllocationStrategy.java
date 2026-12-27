package com.smartparking.strategy.allocation;

import com.smartparking.model.ParkingSpot;
import com.smartparking.model.Vehicle;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.VehicleType;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public class NearestSpotAllocationStrategy implements SpotAllocationStrategy {

    private static final Comparator<ParkingSpot> SPOT_ALLOCATION_ORDER =
            Comparator.comparingInt(ParkingSpot::getFloorNumber)
                    .thenComparing(ParkingSpot::getSpotCode);

    @Override
    public Optional<ParkingSpot> findBestSpot(List<ParkingSpot> availableSpots, Vehicle vehicle) {
        if (availableSpots == null || vehicle == null) {
            return Optional.empty();
        }

        List<SpotType> priorityOrder = getPriorityOrder(vehicle);
        for (SpotType preferredSpotType : priorityOrder) {
            Optional<ParkingSpot> matchedSpot = availableSpots.stream()
                    .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.AVAILABLE)
                    .filter(parkingSpot -> parkingSpot.getSpotType() == preferredSpotType)
                    .filter(parkingSpot -> parkingSpot.canFit(vehicle))
                    .min(SPOT_ALLOCATION_ORDER);
            if (matchedSpot.isPresent()) {
                return matchedSpot;
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<ParkingSpot> findBestStandardStagingSpot(List<ParkingSpot> availableSpots) {
        if (availableSpots == null) {
            return Optional.empty();
        }
        return findFirstByType(availableSpots, SpotType.COMPACT)
                .or(() -> findFirstByType(availableSpots, SpotType.LARGE));
    }

    @Override
    public Optional<ParkingSpot> findBestAvailableEvSpot(List<ParkingSpot> availableSpots) {
        if (availableSpots == null) {
            return Optional.empty();
        }
        return findFirstByType(availableSpots, SpotType.EV_CHARGING);
    }

    @Override
    public RateType resolveBilledRateType(Vehicle vehicle, ParkingSpot assignedSpot, boolean explicitUpgrade) {
        if (vehicle.getType() == VehicleType.EV_CAR
                && vehicle.requiresCharging()
                && assignedSpot.getSpotType() == SpotType.EV_CHARGING) {
            return RateType.EV_BAY;
        }
        if (explicitUpgrade) {
            return assignedSpot.getDefaultRateType();
        }
        return vehicle.getType().getBaseRateType();
    }

    private Optional<ParkingSpot> findFirstByType(List<ParkingSpot> availableSpots, SpotType spotType) {
        return availableSpots.stream()
                .filter(parkingSpot -> parkingSpot.getStatus() == SpotStatus.AVAILABLE)
                .filter(parkingSpot -> parkingSpot.getSpotType() == spotType)
                .min(SPOT_ALLOCATION_ORDER);
    }

    private List<SpotType> getPriorityOrder(Vehicle vehicle) {
        return switch (vehicle.getType()) {
            case BIKE -> List.of(SpotType.BIKE, SpotType.COMPACT, SpotType.LARGE);
            case CAR -> List.of(SpotType.COMPACT, SpotType.LARGE);
            case TRUCK -> List.of(SpotType.LARGE);
            case EV_CAR -> vehicle.requiresCharging()
                    ? List.of(SpotType.EV_CHARGING)
                    : List.of(SpotType.COMPACT, SpotType.LARGE, SpotType.EV_CHARGING);
        };
    }
}
