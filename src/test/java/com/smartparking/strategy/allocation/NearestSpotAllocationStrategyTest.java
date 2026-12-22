package com.smartparking.strategy.allocation;

import com.smartparking.model.BikeSpot;
import com.smartparking.model.CompactSpot;
import com.smartparking.model.EVChargingSpot;
import com.smartparking.model.LargeSpot;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleFactory;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.VehicleType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NearestSpotAllocationStrategyTest {

    private final SpotAllocationStrategy allocationStrategy = new NearestSpotAllocationStrategy();

    @Test
    void bikeShouldPickLowestFloorBikeSpotFirstAndIgnoreOccupiedOrMaintenance() {
        List<ParkingSpot> parkingSpots = List.of(
                new BikeSpot(1, 1, 1, "F1-B01", SpotStatus.OCCUPIED),
                new BikeSpot(2, 1, 1, "F1-B02", SpotStatus.MAINTENANCE),
                new CompactSpot(3, 1, 1, "F1-C01", SpotStatus.AVAILABLE),
                new BikeSpot(4, 2, 2, "F2-B01", SpotStatus.AVAILABLE)
        );
        Vehicle bike = VehicleFactory.create(1, "MH12BK0001", VehicleType.BIKE, false);

        Optional<ParkingSpot> allocatedSpot = allocationStrategy.findBestSpot(parkingSpots, bike);
        assertTrue(allocatedSpot.isPresent());
        assertEquals("F2-B01", allocatedSpot.get().getSpotCode());
    }

    @Test
    void bikeOverflowingIntoLargeSpotShouldProtectBikeRateUnlessExplicitUpgrade() {
        ParkingSpot largeSpot = new LargeSpot(1, 2, 2, "F2-L01", SpotStatus.AVAILABLE);
        Vehicle bike = VehicleFactory.create(1, "MH12BK0002", VehicleType.BIKE, false);

        Optional<ParkingSpot> allocatedSpot = allocationStrategy.findBestSpot(List.of(largeSpot), bike);
        assertTrue(allocatedSpot.isPresent());
        assertEquals("F2-L01", allocatedSpot.get().getSpotCode());
        assertEquals(RateType.BIKE, allocationStrategy.resolveBilledRateType(bike, largeSpot, false));
        assertEquals(RateType.LARGE, allocationStrategy.resolveBilledRateType(bike, largeSpot, true));
    }

    @Test
    void evCarRequiringChargingShouldOnlyPickEvBayAndBillEvRate() {
        List<ParkingSpot> parkingSpots = List.of(
                new CompactSpot(1, 1, 1, "F1-C01", SpotStatus.AVAILABLE),
                new EVChargingSpot(2, 1, 1, "F1-EV02", SpotStatus.AVAILABLE, new BigDecimal("50.00")),
                new EVChargingSpot(3, 1, 1, "F1-EV01", SpotStatus.AVAILABLE, new BigDecimal("7.00"))
        );
        Vehicle evCarWithCharging = VehicleFactory.create(1, "MH14EV1001", VehicleType.EV_CAR, true);

        Optional<ParkingSpot> allocatedSpot = allocationStrategy.findBestSpot(parkingSpots, evCarWithCharging);
        assertTrue(allocatedSpot.isPresent());
        assertEquals("F1-EV01", allocatedSpot.get().getSpotCode());
        assertEquals(
                RateType.EV_BAY,
                allocationStrategy.resolveBilledRateType(evCarWithCharging, allocatedSpot.get(), false)
        );
    }

    @Test
    void evCarNotNeedingChargingFallsBackToEvBayOnlyWhenStandardFullWithCompactRateProtection() {
        ParkingSpot evChargingSpot = new EVChargingSpot(
                1, 1, 1, "F1-EV01", SpotStatus.AVAILABLE, new BigDecimal("7.00")
        );
        Vehicle evCarWithoutCharging = VehicleFactory.create(1, "MH14EV1002", VehicleType.EV_CAR, false);

        Optional<ParkingSpot> allocatedSpot = allocationStrategy.findBestSpot(
                List.of(evChargingSpot), evCarWithoutCharging
        );
        assertTrue(allocatedSpot.isPresent());
        assertEquals("F1-EV01", allocatedSpot.get().getSpotCode());
        assertEquals(
                RateType.COMPACT,
                allocationStrategy.resolveBilledRateType(evCarWithoutCharging, evChargingSpot, false)
        );
    }

    @Test
    void truckShouldRejectCompactAndBikeSpots() {
        List<ParkingSpot> parkingSpots = List.of(
                new BikeSpot(1, 1, 1, "F1-B01", SpotStatus.AVAILABLE),
                new CompactSpot(2, 1, 1, "F1-C01", SpotStatus.AVAILABLE),
                new EVChargingSpot(3, 1, 1, "F1-EV01", SpotStatus.AVAILABLE, new BigDecimal("50.00"))
        );
        Vehicle truck = VehicleFactory.create(1, "MH12TR0001", VehicleType.TRUCK, false);

        Optional<ParkingSpot> allocatedSpot = allocationStrategy.findBestSpot(parkingSpots, truck);
        assertTrue(allocatedSpot.isEmpty());
    }
}
