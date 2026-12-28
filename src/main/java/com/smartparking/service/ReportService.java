package com.smartparking.service;

import com.smartparking.model.DailyRevenueReport;
import com.smartparking.model.EvUsageReport;
import com.smartparking.model.SpotTypeUtilization;
import com.smartparking.repository.ReportRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public class ReportService {

    private final ReportRepository reportRepository;

    public ReportService(ReportRepository reportRepository) {
        this.reportRepository = Objects.requireNonNull(reportRepository);
    }

    public DailyRevenueReport getDailyRevenue(LocalDate reportDate) {
        LocalDate targetDate = reportDate != null ? reportDate : LocalDate.now();
        return reportRepository.getDailyRevenue(targetDate);
    }

    public EvUsageReport getEvUsageReport(LocalDate reportDate) {
        LocalDate targetDate = reportDate != null ? reportDate : LocalDate.now();
        return reportRepository.getEvUsageReport(targetDate);
    }

    public List<SpotTypeUtilization> getSpotUtilization() {
        return reportRepository.getSpotUtilizationByType();
    }
}
