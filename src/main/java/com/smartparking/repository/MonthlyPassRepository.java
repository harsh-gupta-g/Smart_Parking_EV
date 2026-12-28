package com.smartparking.repository;

import com.smartparking.model.MonthlyPass;

import java.time.LocalDate;
import java.util.Optional;

public interface MonthlyPassRepository {

    Optional<MonthlyPass> findActiveByPlate(String licensePlate, LocalDate targetDate);
}
