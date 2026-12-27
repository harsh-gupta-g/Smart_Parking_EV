package com.smartparking.service;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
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
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class AdminConfigService {

    private final TariffRepository tariffRepository;
    private final MonthlyPassRepository monthlyPassRepository;
    private final AuditLogRepository auditLogRepository;

    public AdminConfigService(
            TariffRepository tariffRepository,
            MonthlyPassRepository monthlyPassRepository,
            AuditLogRepository auditLogRepository
    ) {
        this.tariffRepository = Objects.requireNonNull(tariffRepository);
        this.monthlyPassRepository = Objects.requireNonNull(monthlyPassRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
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

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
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
                connection.commit();
            } catch (RuntimeException runtimeException) {
                connection.rollback();
                throw runtimeException;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while updating tariff", sqlException);
        }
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
        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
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
                connection.commit();
            } catch (RuntimeException runtimeException) {
                connection.rollback();
                throw runtimeException;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while updating system settings", sqlException);
        }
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
        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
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
                connection.commit();
                return savedPass;
            } catch (RuntimeException runtimeException) {
                connection.rollback();
                throw runtimeException;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while saving monthly pass", sqlException);
        }
    }

    public void deactivatePass(String actorUsername, String rawLicensePlate)
            throws ValidationException, SpotOperationException {
        String normalizedPlate;
        try {
            normalizedPlate = Vehicle.normalizePlate(rawLicensePlate);
        } catch (IllegalArgumentException illegalArgumentException) {
            throw new ValidationException(illegalArgumentException.getMessage());
        }

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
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
                connection.commit();
            } catch (SpotOperationException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed while deactivating monthly pass", sqlException);
        }
    }

    private void validateNonNegative(BigDecimal decimalValue, String fieldLabel) throws ValidationException {
        if (decimalValue == null || decimalValue.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException(fieldLabel + " cannot be negative.");
        }
    }
}
