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
    private List<MonthlyPass> passes;
    private MonthlyPassRepository monthlyPassRepository;
    private List<String> auditEntries;
    private AdminConfigService adminConfigService;

    @BeforeEach
    void setUp() {
        tariffsByRate = new EnumMap<>(RateType.class);
        settings = new LinkedHashMap<>();
        passes = new ArrayList<>();
        auditEntries = new ArrayList<>();

        TariffRepository tariffRepository = new LocalTariffRepository();
        monthlyPassRepository = new LocalPassRepository();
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
        assertFalse(passes.get(0).isActive());

        assertThrows(
                SpotOperationException.class,
                () -> adminConfigService.deactivatePass("admin", "KA01AB1234")
        );
    }

    @Test
    void earlyRenewalShouldPreserveCurrentActivePeriodAndAddNextPeriod() throws ValidationException {
        LocalDate decemberStart = LocalDate.of(2026, 12, 1);
        LocalDate decemberEnd = LocalDate.of(2026, 12, 31);
        LocalDate januaryStart = LocalDate.of(2027, 1, 1);
        LocalDate januaryEnd = LocalDate.of(2027, 1, 31);

        adminConfigService.registerOrRenewPass("admin", "KA01RN9999", "Alice", decemberStart, decemberEnd);
        adminConfigService.registerOrRenewPass("admin", "KA01RN9999", "Alice", januaryStart, januaryEnd);

        assertEquals(2, passes.size());
        assertTrue(monthlyPassRepository.findActiveByPlate("KA01RN9999", LocalDate.of(2026, 12, 21)).isPresent());
        assertTrue(monthlyPassRepository.findActiveByPlate("KA01RN9999", LocalDate.of(2027, 1, 15)).isPresent());

        assertThrows(
                ValidationException.class,
                () -> adminConfigService.registerOrRenewPass(
                        "admin",
                        "KA01RN9999",
                        "Alice",
                        LocalDate.of(2026, 12, 15),
                        LocalDate.of(2027, 1, 10)
                )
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

        private long sequence = 1L;

        @Override
        public Optional<MonthlyPass> findActiveByPlate(String licensePlate, LocalDate targetDate) {
            return passes.stream()
                    .filter(pass -> pass.getLicensePlate().equals(licensePlate) && pass.isValidOn(targetDate))
                    .findFirst();
        }

        @Override
        public List<MonthlyPass> findAllOrdered() {
            return new ArrayList<>(passes);
        }

        @Override
        public List<MonthlyPass> findActiveByPlateForUpdate(Connection connection, String licensePlate) {
            return passes.stream()
                    .filter(pass -> pass.getLicensePlate().equals(licensePlate) && pass.isActive())
                    .toList();
        }

        @Override
        public MonthlyPass upsertPass(
                Connection connection, String licensePlate, String holderName, LocalDate validFrom, LocalDate validUntil
        ) {
            for (int index = 0; index < passes.size(); index++) {
                MonthlyPass existingPass = passes.get(index);
                if (existingPass.getLicensePlate().equals(licensePlate)
                        && existingPass.getValidFrom().equals(validFrom)
                        && existingPass.getValidUntil().equals(validUntil)) {
                    MonthlyPass updatedPass = new MonthlyPass(
                            existingPass.getId(), licensePlate, holderName, validFrom, validUntil, true
                    );
                    passes.set(index, updatedPass);
                    return updatedPass;
                }
            }
            MonthlyPass newPass = new MonthlyPass(
                    sequence++, licensePlate, holderName, validFrom, validUntil, true
            );
            passes.add(newPass);
            return newPass;
        }

        @Override
        public boolean deactivateByPlate(Connection connection, String licensePlate) {
            boolean deactivatedAny = false;
            for (int index = 0; index < passes.size(); index++) {
                MonthlyPass existingPass = passes.get(index);
                if (existingPass.getLicensePlate().equals(licensePlate) && existingPass.isActive()) {
                    passes.set(index, new MonthlyPass(
                            existingPass.getId(), existingPass.getLicensePlate(), existingPass.getHolderName(),
                            existingPass.getValidFrom(), existingPass.getValidUntil(), false
                    ));
                    deactivatedAny = true;
                }
            }
            return deactivatedAny;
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
