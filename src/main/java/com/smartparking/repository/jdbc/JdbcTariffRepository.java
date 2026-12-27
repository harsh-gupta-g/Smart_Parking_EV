package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.RateType;
import com.smartparking.repository.TariffRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class JdbcTariffRepository implements TariffRepository {

    private static final String BASE_SELECT_SQL = """
            SELECT id, rate_type, base_first_2hrs, extra_per_hour, weekend_flat_rate,
                   ev_per_kwh, ev_grace_minutes, ev_idle_per_min
            FROM tariff_configs
            """;

    private static final String FIND_BY_RATE_TYPE_SQL = BASE_SELECT_SQL + " WHERE rate_type = ?";

    private static final String FIND_ALL_SQL = BASE_SELECT_SQL + " ORDER BY id ASC";

    private static final String UPDATE_TARIFF_SQL = """
            UPDATE tariff_configs
            SET base_first_2hrs = ?, extra_per_hour = ?, weekend_flat_rate = ?,
                ev_per_kwh = ?, ev_grace_minutes = ?, ev_idle_per_min = ?
            WHERE rate_type = ?
            """;

    private static final String GET_SETTING_SQL = """
            SELECT setting_value
            FROM system_settings
            WHERE setting_key = ?
            """;

    private static final String FIND_ALL_SETTINGS_SQL = """
            SELECT setting_key, setting_value
            FROM system_settings
            ORDER BY setting_key ASC
            """;

    private static final String UPSERT_SETTING_SQL = """
            INSERT INTO system_settings (setting_key, setting_value)
            VALUES (?, ?)
            ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value)
            """;

    @Override
    public Optional<TariffConfig> findByRateType(RateType rateType) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_BY_RATE_TYPE_SQL)) {
            preparedStatement.setString(1, rateType.name());
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to fetch tariff for " + rateType, sqlException);
        }
    }

    @Override
    public List<TariffConfig> findAllOrdered() {
        List<TariffConfig> tariffConfigs = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ALL_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                tariffConfigs.add(mapRow(resultSet));
            }
            return tariffConfigs;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to load tariff configurations", sqlException);
        }
    }

    @Override
    public void updateTariff(Connection connection, TariffConfig updatedTariff) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(UPDATE_TARIFF_SQL)) {
            preparedStatement.setBigDecimal(1, updatedTariff.getBaseFirst2Hrs());
            preparedStatement.setBigDecimal(2, updatedTariff.getExtraPerHour());
            preparedStatement.setBigDecimal(3, updatedTariff.getWeekendFlatRate());
            preparedStatement.setBigDecimal(4, updatedTariff.getEvPerKwh());
            preparedStatement.setInt(5, updatedTariff.getEvGraceMinutes());
            preparedStatement.setBigDecimal(6, updatedTariff.getEvIdlePerMin());
            preparedStatement.setString(7, updatedTariff.getRateType().name());
            int updatedRows = preparedStatement.executeUpdate();
            if (updatedRows != 1) {
                throw new DatabaseException("Tariff row not found for " + updatedTariff.getRateType(), null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to update tariff for " + updatedTariff.getRateType(), sqlException);
        }
    }

    @Override
    public Optional<String> getSetting(String settingKey) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(GET_SETTING_SQL)) {
            preparedStatement.setString(1, settingKey);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                return resultSet.next()
                        ? Optional.ofNullable(resultSet.getString("setting_value"))
                        : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to read system setting " + settingKey, sqlException);
        }
    }

    @Override
    public Map<String, String> findAllSettings() {
        Map<String, String> settingsMap = new LinkedHashMap<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ALL_SETTINGS_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                settingsMap.put(resultSet.getString("setting_key"), resultSet.getString("setting_value"));
            }
            return settingsMap;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to load system settings", sqlException);
        }
    }

    @Override
    public void upsertSetting(Connection connection, String settingKey, String settingValue) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(UPSERT_SETTING_SQL)) {
            preparedStatement.setString(1, settingKey);
            preparedStatement.setString(2, settingValue);
            preparedStatement.executeUpdate();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to update system setting " + settingKey, sqlException);
        }
    }

    private TariffConfig mapRow(ResultSet resultSet) throws SQLException {
        return new TariffConfig(
                resultSet.getLong("id"),
                RateType.valueOf(resultSet.getString("rate_type")),
                resultSet.getBigDecimal("base_first_2hrs"),
                resultSet.getBigDecimal("extra_per_hour"),
                resultSet.getBigDecimal("weekend_flat_rate"),
                resultSet.getBigDecimal("ev_per_kwh"),
                resultSet.getInt("ev_grace_minutes"),
                resultSet.getBigDecimal("ev_idle_per_min")
        );
    }
}
