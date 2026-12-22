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
import java.util.Optional;

public class JdbcTariffRepository implements TariffRepository {

    private static final String FIND_BY_RATE_TYPE_SQL = """
            SELECT id, rate_type, base_first_2hrs, extra_per_hour, weekend_flat_rate,
                   ev_per_kwh, ev_grace_minutes, ev_idle_per_min
            FROM tariff_configs
            WHERE rate_type = ?
            """;

    private static final String GET_SETTING_SQL = """
            SELECT setting_value
            FROM system_settings
            WHERE setting_key = ?
            """;

    @Override
    public Optional<TariffConfig> findByRateType(RateType rateType) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_BY_RATE_TYPE_SQL)) {
            preparedStatement.setString(1, rateType.name());
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(new TariffConfig(
                            resultSet.getLong("id"),
                            RateType.valueOf(resultSet.getString("rate_type")),
                            resultSet.getBigDecimal("base_first_2hrs"),
                            resultSet.getBigDecimal("extra_per_hour"),
                            resultSet.getBigDecimal("weekend_flat_rate"),
                            resultSet.getBigDecimal("ev_per_kwh"),
                            resultSet.getInt("ev_grace_minutes"),
                            resultSet.getBigDecimal("ev_idle_per_min")
                    ));
                }
                return Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to fetch tariff for " + rateType, sqlException);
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
}
