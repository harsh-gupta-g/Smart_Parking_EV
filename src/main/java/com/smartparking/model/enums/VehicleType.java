package com.smartparking.model.enums;

public enum VehicleType {
    BIKE(RateType.BIKE),
    CAR(RateType.COMPACT),
    EV_CAR(RateType.COMPACT),
    TRUCK(RateType.LARGE);

    private final RateType baseRateType;

    VehicleType(RateType baseRateType) {
        this.baseRateType = baseRateType;
    }

    public RateType getBaseRateType() {
        return baseRateType;
    }
}
