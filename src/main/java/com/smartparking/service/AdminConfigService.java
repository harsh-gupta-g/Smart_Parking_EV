package com.smartparking.service;

import com.smartparking.config.TransactionRunner;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.MonthlyPass;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.Vehicle;
import com.smartparking.model.enums.RateType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.MonthlyPassRepository;
import com.smartparking.repository.TariffRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class AdminConfigService {

    private final TariffRepository tariffRepository;
    private final MonthlyPassRepository monthlyPassRepository;
    private final AuditLogRepository auditLogRepository;
    private final TransactionRunner transactionRunner;

    public AdminConfigService(
            TariffRepository tariffRepository,
            MonthlyPassRepository monthlyPassRepository,
            AuditLogRepository auditLogRepository,
            TransactionRunner transactionRunner
    ) {
        this.tariffRepository = Objects.requireNonNull(tariffRepository);
        this.monthlyPassRepository = Objects.requireNonNull(monthlyPassRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.transactionRunner = Objects.requireNonNull(transactionRunner);
    }

    public List<TariffConfig> getAllTariffs() {
        return tariffRepository.findAllOrdered();
    }

    public Map<String, String> getAllSettings() {
        return tariffRepository.findAllSettings();
    }

    public void updateTariffRates(
            String actorUsername,
            RateType rateType,
            BigDecimal baseFirst2Hours,
            BigDecimal extraPerHour,
            BigDecimal weekendFlatRate,
            BigDecimal evPerKwh,
            int evGraceMinutes,
            BigDecimal evIdlePerMinute
    ) throws ValidationException {
        if (rateType == null) {
            throw new ValidationException("Rate type is required.");
        }
        validateNonNegative(baseFirst2Hours, "Base first 2 hours rate");
        validateNonNegative(extraPerHour, "Extra hourly rate");
        validateNonNegative(weekendFlatRate, "Weekend flat rate");
        validateNonNegative(evPerKwh, "EV per-kWh rate");
        validateNonNegative(evIdlePerMinute, "EV idle per-minute rate");
        if (evGraceMinutes < 0) {
            throw new ValidationException("EV grace minutes cannot be negative.");
        }

        TariffConfig updatedTariff = new TariffConfig(
                0L,
                rateType,
                baseFirst2Hours.setScale(2, RoundingMode.HALF_UP),
                extraPerHour.setScale(2, RoundingMode.HALF_UP),
                weekendFlatRate.setScale(2, RoundingMode.HALF_UP),
                evPerKwh.setScale(2, RoundingMode.HALF_UP),
                evGraceMinutes,
                evIdlePerMinute.setScale(2, RoundingMode.HALF_UP)
        );

        transactionRunner.inTransaction(connection -> {
            tariffRepository.updateTariff(connection, updatedTariff);
            String auditDetails = String.format(
                    "Base=%.2f, Extra=%.2f, Weekend=%.2f, kWh=%.2f, Grace=%dm, Idle=%.2f",
                    updatedTariff.getBaseFirst2Hrs(),
                    updatedTariff.getExtraPerHour(),
                    updatedTariff.getWeekendFlatRate(),
                    updatedTariff.getEvPerKwh(),
                    updatedTariff.getEvGraceMinutes(),
                    updatedTariff.getEvIdlePerMin()
            );
            auditLogRepository.log(connection, actorUsername, "UPDATE_TARIFF", rateType.name(), auditDetails);
            return null;
        });
    }

    public void updateOperationalSettings(
            String actorUsername,
            int surgeThresholdPercent,
            BigDecimal surgeMultiplier,
            boolean weekendFlatEnabled
    ) throws ValidationException {
        if (surgeThresholdPercent < 1 || surgeThresholdPercent > 100) {
            throw new ValidationException("Surge occupancy threshold must be between 1 and 100.");
        }
        if (surgeMultiplier == null || surgeMultiplier.compareTo(BigDecimal.ONE) < 0) {
            throw new ValidationException("Surge multiplier must be 1.00 or higher.");
        }

        BigDecimal scaledMultiplier = surgeMultiplier.setScale(2, RoundingMode.HALF_UP);
        transactionRunner.inTransaction(connection -> {
            tariffRepository.upsertSetting(
                    connection,
                    "surge_occupancy_threshold_pct",
                    String.valueOf(surgeThresholdPercent)
            );
            tariffRepository.upsertSetting(
                    connection,
                    "surge_multiplier",
                    scaledMultiplier.toPlainString()
            );
            tariffRepository.upsertSetting(
                    connection,
                    "weekend_flat_enabled",
                    String.valueOf(weekendFlatEnabled)
            );

            String auditDetails = String.format(
                    "SurgeThreshold=%d%%, Surge=%.2fx, WeekendFlat=%s",
                    surgeThresholdPercent, scaledMultiplier, weekendFlatEnabled
            );
            auditLogRepository.log(connection, actorUsername, "UPDATE_SETTINGS", "FACILITY", auditDetails);
            return null;
        });
    }

    public List<MonthlyPass> getAllMonthlyPasses() {
        return monthlyPassRepository.findAllOrdered();
    }

    public MonthlyPass registerOrRenewPass(
            String actorUsername,
            String rawLicensePlate,
            String holderName,
            LocalDate validFrom,
            LocalDate validUntil
    ) throws ValidationException {
        String normalizedPlate;
        try {
            normalizedPlate = Vehicle.normalizePlate(rawLicensePlate);
        } catch (IllegalArgumentException illegalArgumentException) {
            throw new ValidationException(illegalArgumentException.getMessage());
        }
        if (holderName == null || holderName.isBlank()) {
            throw new ValidationException("Holder name cannot be blank.");
        }
        if (validFrom == null || validUntil == null || validUntil.isBefore(validFrom)) {
            throw new ValidationException("Valid-until date must be on or after valid-from date.");
        }

        String trimmedHolderName = holderName.trim();
        return transactionRunner.inTransaction(connection -> {
            List<MonthlyPass> existingActivePasses =
                    monthlyPassRepository.findActiveByPlateForUpdate(connection, normalizedPlate);
            for (MonthlyPass existingPass : existingActivePasses) {
                boolean sameExactPeriod = existingPass.getValidFrom().equals(validFrom)
                        && existingPass.getValidUntil().equals(validUntil);
                boolean overlapsExistingPeriod = !validUntil.isBefore(existingPass.getValidFrom())
                        && !validFrom.isAfter(existingPass.getValidUntil());
                if (!sameExactPeriod && overlapsExistingPeriod) {
                    throw new ValidationException(String.format(
                            "Plate %s already has an active overlapping pass (%s to %s). "
                                    + "Use non-overlapping dates or deactivate the existing pass first.",
                            normalizedPlate,
                            existingPass.getValidFrom(),
                            existingPass.getValidUntil()
                    ));
                }
            }

            MonthlyPass savedPass = monthlyPassRepository.upsertPass(
                    connection, normalizedPlate, trimmedHolderName, validFrom, validUntil
            );
            auditLogRepository.log(
                    connection,
                    actorUsername,
                    "UPSERT_PASS",
                    normalizedPlate,
                    String.format("Holder=%s, %s to %s", trimmedHolderName, validFrom, validUntil)
            );
            return savedPass;
        });
    }

    public void deactivatePass(String actorUsername, String rawLicensePlate)
            throws ValidationException, SpotOperationException {
        String normalizedPlate;
        try {
            normalizedPlate = Vehicle.normalizePlate(rawLicensePlate);
        } catch (IllegalArgumentException illegalArgumentException) {
            throw new ValidationException(illegalArgumentException.getMessage());
        }

        transactionRunner.inTransaction(connection -> {
            boolean wasUpdated = monthlyPassRepository.deactivateByPlate(connection, normalizedPlate);
            if (!wasUpdated) {
                throw new SpotOperationException(
                        "No active monthly pass found for plate " + normalizedPlate + "."
                );
            }
            auditLogRepository.log(
                    connection,
                    actorUsername,
                    "DEACTIVATE_PASS",
                    normalizedPlate,
                    "Monthly pass deactivated"
            );
            return null;
        });
    }

    private void validateNonNegative(BigDecimal decimalValue, String fieldLabel) throws ValidationException {
        if (decimalValue == null || decimalValue.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException(fieldLabel + " cannot be negative.");
        }
    }
}
