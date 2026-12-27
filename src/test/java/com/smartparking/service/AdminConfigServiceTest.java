package com.smartparking.service;

import com.smartparking.config.TransactionRunner;
import com.smartparking.exception.SpotOperationException;
import com.smartparking.exception.ValidationException;
import com.smartparking.model.MonthlyPass;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.RateType;
import com.smartparking.repository.AuditLogRepository;
import com.smartparking.repository.MonthlyPassRepository;
import com.smartparking.repository.TariffRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminConfigServiceTest {

    private Map<RateType, TariffConfig> tariffsByRate;
    private Map<String, String> settings;
    private Map<String, MonthlyPass> passesByPlate;
    private List<String> auditEntries;
    private AdminConfigService adminConfigService;

    @BeforeEach
    void setUp() {
        tariffsByRate = new EnumMap<>(RateType.class);
        settings = new LinkedHashMap<>();
        passesByPlate = new LinkedHashMap<>();
        auditEntries = new ArrayList<>();

        TariffRepository tariffRepository = new LocalTariffRepository();
        MonthlyPassRepository monthlyPassRepository = new LocalPassRepository();
        AuditLogRepository auditLogRepository = new LocalAuditRepository();
        TransactionRunner transactionRunner = new DirectTransactionRunner();

        adminConfigService = new AdminConfigService(
                tariffRepository,
                monthlyPassRepository,
                auditLogRepository,
                transactionRunner
        );
    }

    @Test
    void updateTariffRatesShouldPersistScaledValuesAndRejectNegatives() throws ValidationException {
        adminConfigService.updateTariffRates(
                "admin",
                RateType.COMPACT,
                new BigDecimal("45.5"),
                new BigDecimal("22.0"),
                new BigDecimal("140.0"),
                BigDecimal.ZERO,
                15,
                BigDecimal.ZERO
        );

        TariffConfig savedTariff = tariffsByRate.get(RateType.COMPACT);
        assertEquals(new BigDecimal("45.50"), savedTariff.getBaseFirst2Hrs());
        assertTrue(auditEntries.get(0).contains("UPDATE_TARIFF"));

        assertThrows(
                ValidationException.class,
                () -> adminConfigService.updateTariffRates(
                        "admin",
                        RateType.COMPACT,
                        new BigDecimal("-1.00"),
                        BigDecimal.ONE,
                        BigDecimal.TEN,
                        BigDecimal.ZERO,
                        15,
                        BigDecimal.ZERO
                )
        );
    }

    @Test
    void updateOperationalSettingsShouldValidateBoundsAndSaveAllThreeKeys() throws ValidationException {
        assertThrows(
                ValidationException.class,
                () -> adminConfigService.updateOperationalSettings("admin", 0, new BigDecimal("1.25"), true)
        );
        assertThrows(
                ValidationException.class,
                () -> adminConfigService.updateOperationalSettings("admin", 80, new BigDecimal("0.90"), true)
        );

        adminConfigService.updateOperationalSettings("admin", 75, new BigDecimal("1.5"), false);

        assertEquals("75", settings.get("surge_occupancy_threshold_pct"));
        assertEquals("1.50", settings.get("surge_multiplier"));
        assertEquals("false", settings.get("weekend_flat_enabled"));
    }

    @Test
    void registerAndDeactivateMonthlyPassShouldEnforceDatesAndActiveLookup()
            throws ValidationException, SpotOperationException {
        LocalDate startDate = LocalDate.of(2026, 12, 1);
        LocalDate endDate = LocalDate.of(2026, 12, 31);

        assertThrows(
                ValidationException.class,
                () -> adminConfigService.registerOrRenewPass("admin", "ka01ab1234", "Alice", endDate, startDate)
        );

        MonthlyPass savedPass = adminConfigService.registerOrRenewPass(
                "admin", " ka 01 ab 1234 ", "Alice", startDate, endDate
        );
        assertEquals("KA01AB1234", savedPass.getLicensePlate());
        assertTrue(savedPass.isActive());

        adminConfigService.deactivatePass("admin", "KA01AB1234");
        assertFalse(passesByPlate.get("KA01AB1234").isActive());

        assertThrows(
                SpotOperationException.class,
                () -> adminConfigService.deactivatePass("admin", "KA01AB1234")
        );
    }

    private static final class DirectTransactionRunner implements TransactionRunner {

        @Override
        public <R, E extends Exception> R inTransaction(TransactionCallback<R, E> callback) throws E {
            try {
                return callback.execute(null);
            } catch (SQLException sqlException) {
                throw new RuntimeException(sqlException);
            }
        }
    }

    private final class LocalTariffRepository implements TariffRepository {

        @Override
        public Optional<TariffConfig> findByRateType(RateType rateType) {
            return Optional.ofNullable(tariffsByRate.get(rateType));
        }

        @Override
        public List<TariffConfig> findAllOrdered() {
            return new ArrayList<>(tariffsByRate.values());
        }

        @Override
        public void updateTariff(Connection connection, TariffConfig updatedTariff) {
            tariffsByRate.put(updatedTariff.getRateType(), updatedTariff);
        }

        @Override
        public Optional<String> getSetting(String settingKey) {
            return Optional.ofNullable(settings.get(settingKey));
        }

        @Override
        public Map<String, String> findAllSettings() {
            return new LinkedHashMap<>(settings);
        }

        @Override
        public void upsertSetting(Connection connection, String settingKey, String settingValue) {
            settings.put(settingKey, settingValue);
        }
    }

    private final class LocalPassRepository implements MonthlyPassRepository {

        @Override
        public Optional<MonthlyPass> findActiveByPlate(String licensePlate, LocalDate targetDate) {
            MonthlyPass pass = passesByPlate.get(licensePlate);
            if (pass != null && pass.isValidOn(targetDate)) {
                return Optional.of(pass);
            }
            return Optional.empty();
        }

        @Override
        public List<MonthlyPass> findAllOrdered() {
            return new ArrayList<>(passesByPlate.values());
        }

        @Override
        public MonthlyPass upsertPass(
                Connection connection, String licensePlate, String holderName, LocalDate validFrom, LocalDate validUntil
        ) {
            MonthlyPass pass = new MonthlyPass(
                    passesByPlate.size() + 1L, licensePlate, holderName, validFrom, validUntil, true
            );
            passesByPlate.put(licensePlate, pass);
            return pass;
        }

        @Override
        public boolean deactivateByPlate(Connection connection, String licensePlate) {
            MonthlyPass existingPass = passesByPlate.get(licensePlate);
            if (existingPass == null || !existingPass.isActive()) {
                return false;
            }
            passesByPlate.put(licensePlate, new MonthlyPass(
                    existingPass.getId(), existingPass.getLicensePlate(), existingPass.getHolderName(),
                    existingPass.getValidFrom(), existingPass.getValidUntil(), false
            ));
            return true;
        }
    }

    private final class LocalAuditRepository implements AuditLogRepository {

        @Override
        public void log(
                Connection connection, String actorUsername, String actionType, String entityReference, String details
        ) {
            auditEntries.add(actorUsername + "|" + actionType + "|" + entityReference + "|" + details);
        }

        @Override
        public List<String> findRecentFormatted(int limit) {
            return auditEntries;
        }
    }
}
