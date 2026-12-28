package com.smartparking.model;

import java.time.LocalDate;

public class MonthlyPass {

    private final long id;
    private final String licensePlate;
    private final String holderName;
    private final LocalDate validFrom;
    private final LocalDate validUntil;
    private final boolean active;

    public MonthlyPass(
            long id,
            String licensePlate,
            String holderName,
            LocalDate validFrom,
            LocalDate validUntil,
            boolean active
    ) {
        this.id = id;
        this.licensePlate = licensePlate;
        this.holderName = holderName;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.active = active;
    }

    public long getId() {
        return id;
    }

    public String getLicensePlate() {
        return licensePlate;
    }

    public String getHolderName() {
        return holderName;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isValidOn(LocalDate targetDate) {
        return active && !targetDate.isBefore(validFrom) && !targetDate.isAfter(validUntil);
    }
}
