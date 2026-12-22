package com.smartparking.model;

import com.smartparking.model.enums.RateType;

import java.math.BigDecimal;

public class TariffConfig {

    private final long id;
    private final RateType rateType;
    private final BigDecimal baseFirst2Hrs;
    private final BigDecimal extraPerHour;
    private final BigDecimal weekendFlatRate;
    private final BigDecimal evPerKwh;
    private final int evGraceMinutes;
    private final BigDecimal evIdlePerMin;

    public TariffConfig(
            long id,
            RateType rateType,
            BigDecimal baseFirst2Hrs,
            BigDecimal extraPerHour,
            BigDecimal weekendFlatRate,
            BigDecimal evPerKwh,
            int evGraceMinutes,
            BigDecimal evIdlePerMin
    ) {
        this.id = id;
        this.rateType = rateType;
        this.baseFirst2Hrs = baseFirst2Hrs;
        this.extraPerHour = extraPerHour;
        this.weekendFlatRate = weekendFlatRate;
        this.evPerKwh = evPerKwh;
        this.evGraceMinutes = evGraceMinutes;
        this.evIdlePerMin = evIdlePerMin;
    }

    public long getId() {
        return id;
    }

    public RateType getRateType() {
        return rateType;
    }

    public BigDecimal getBaseFirst2Hrs() {
        return baseFirst2Hrs;
    }

    public BigDecimal getExtraPerHour() {
        return extraPerHour;
    }

    public BigDecimal getWeekendFlatRate() {
        return weekendFlatRate;
    }

    public BigDecimal getEvPerKwh() {
        return evPerKwh;
    }

    public int getEvGraceMinutes() {
        return evGraceMinutes;
    }

    public BigDecimal getEvIdlePerMin() {
        return evIdlePerMin;
    }
}
