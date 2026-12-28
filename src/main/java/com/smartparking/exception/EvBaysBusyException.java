package com.smartparking.exception;

import com.smartparking.model.ParkingSpot;

public class EvBaysBusyException extends Exception {

    private final ParkingSpot suggestedStagingSpot;

    public EvBaysBusyException(ParkingSpot suggestedStagingSpot) {
        super("All EV charging bays are busy. Staging spot " + suggestedStagingSpot.getSpotCode() + " is available.");
        this.suggestedStagingSpot = suggestedStagingSpot;
    }

    public ParkingSpot getSuggestedStagingSpot() {
        return suggestedStagingSpot;
    }
}

