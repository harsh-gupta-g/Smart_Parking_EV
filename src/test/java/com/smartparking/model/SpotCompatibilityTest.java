package com.smartparking.model;

import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.VehicleType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotCompatibilityTest {

    private final Vehicle bike = VehicleFactory.create(1, " mh12 ab 1234 ", VehicleType.BIKE, false);
    private final Vehicle car = VehicleFactory.create(2, "MH12CD5678", VehicleType.CAR, false);
    private final Vehicle evCarCharging = VehicleFactory.create(3, "MH14EV0001", VehicleType.EV_CAR, true);
    private final Vehicle evCarNoCharge = VehicleFactory.create(4, "MH14EV0002", VehicleType.EV_CAR, false);
    private final Vehicle truck = VehicleFactory.create(5, "MH12TR9999", VehicleType.TRUCK, false);

    @Test
    void licensePlateShouldBeNormalized() {
        assertEquals("MH12AB1234", bike.getLicensePlate());
    }

    @Test
    void bikeSpotShouldAcceptOnlyBikes() {
        ParkingSpot spot = new BikeSpot(1, 1, 1, "F1-B01", SpotStatus.AVAILABLE);
        assertTrue(spot.canFit(bike));
        assertFalse(spot.canFit(car));
        assertFalse(spot.canFit(evCarNoCharge));
        assertFalse(spot.canFit(truck));
        assertEquals(RateType.BIKE, spot.getDefaultRateType());
    }

    @Test
    void compactSpotShouldAcceptBikesCarsAndEvCarsButNotTrucks() {
        ParkingSpot spot = new CompactSpot(2, 1, 1, "F1-C01", SpotStatus.AVAILABLE);
        assertTrue(spot.canFit(bike));
        assertTrue(spot.canFit(car));
        assertTrue(spot.canFit(evCarCharging));
        assertTrue(spot.canFit(evCarNoCharge));
        assertFalse(spot.canFit(truck));
        assertEquals(RateType.COMPACT, spot.getDefaultRateType());
    }

    @Test
    void largeSpotShouldAcceptAllVehicleTypes() {
        ParkingSpot spot = new LargeSpot(3, 2, 2, "F2-L01", SpotStatus.AVAILABLE);
        assertTrue(spot.canFit(bike));
        assertTrue(spot.canFit(car));
        assertTrue(spot.canFit(evCarNoCharge));
        assertTrue(spot.canFit(truck));
        assertEquals(RateType.LARGE, spot.getDefaultRateType());
    }

    @Test
    void evChargingSpotShouldAcceptOnlyEvCarsAndRequirePositiveKw() {
        ParkingSpot spot = new EVChargingSpot(4, 1, 1, "F1-EV01", SpotStatus.AVAILABLE, new BigDecimal("50.00"));
        assertTrue(spot.canFit(evCarCharging));
        assertTrue(spot.canFit(evCarNoCharge));
        assertFalse(spot.canFit(car));
        assertFalse(spot.canFit(bike));
        assertFalse(spot.canFit(truck));
        assertEquals(RateType.EV_BAY, spot.getDefaultRateType());

        assertThrows(
                IllegalArgumentException.class,
                () -> new EVChargingSpot(5, 1, 1, "F1-EV02", SpotStatus.AVAILABLE, BigDecimal.ZERO)
        );
    }
}
