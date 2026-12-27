package com.smartparking.repository;

import com.smartparking.model.DailyRevenueReport;
import com.smartparking.model.EvUsageReport;
import com.smartparking.model.SpotTypeUtilization;

import java.time.LocalDate;
import java.util.List;

public interface ReportRepository {

    DailyRevenueReport getDailyRevenue(LocalDate reportDate);

    EvUsageReport getEvUsageReport(LocalDate reportDate);

    List<SpotTypeUtilization> getSpotUtilizationByType();
}
