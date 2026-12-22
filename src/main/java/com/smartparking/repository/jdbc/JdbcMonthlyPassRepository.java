package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.MonthlyPass;
import com.smartparking.repository.MonthlyPassRepository;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;

public class JdbcMonthlyPassRepository implements MonthlyPassRepository {

    private static final String FIND_ACTIVE_BY_PLATE_SQL = """
            SELECT id, license_plate, holder_name, valid_from, valid_until, is_active
            FROM monthly_passes
            WHERE license_plate = ?
              AND is_active = TRUE
              AND valid_from <= ?
              AND valid_until >= ?
            """;

    @Override
    public Optional<MonthlyPass> findActiveByPlate(String licensePlate, LocalDate targetDate) {
        Date sqlDate = Date.valueOf(targetDate);
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ACTIVE_BY_PLATE_SQL)) {
            preparedStatement.setString(1, licensePlate);
            preparedStatement.setDate(2, sqlDate);
            preparedStatement.setDate(3, sqlDate);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(new MonthlyPass(
                            resultSet.getLong("id"),
                            resultSet.getString("license_plate"),
                            resultSet.getString("holder_name"),
                            resultSet.getDate("valid_from").toLocalDate(),
                            resultSet.getDate("valid_until").toLocalDate(),
                            resultSet.getBoolean("is_active")
                    ));
                }
                return Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to verify monthly pass for " + licensePlate, sqlException);
        }
    }
}
