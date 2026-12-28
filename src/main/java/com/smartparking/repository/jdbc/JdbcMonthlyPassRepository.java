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
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcMonthlyPassRepository implements MonthlyPassRepository {

    private static final String BASE_SELECT_SQL = """
            SELECT id, license_plate, holder_name, valid_from, valid_until, is_active
            FROM monthly_passes
            """;

    private static final String FIND_ACTIVE_BY_PLATE_SQL = BASE_SELECT_SQL + """
            WHERE license_plate = ?
              AND is_active = TRUE
              AND valid_from <= ?
              AND valid_until >= ?
            ORDER BY valid_until DESC, id DESC
            LIMIT 1
            """;

    private static final String FIND_ACTIVE_FOR_PLATE_FOR_UPDATE_SQL = BASE_SELECT_SQL + """
            WHERE license_plate = ?
              AND is_active = TRUE
            ORDER BY valid_from ASC, id ASC
            FOR UPDATE
            """;

    private static final String FIND_ALL_SQL =
            BASE_SELECT_SQL + " ORDER BY is_active DESC, valid_until DESC, id DESC";

    private static final String UPSERT_PASS_SQL = """
            INSERT INTO monthly_passes (license_plate, holder_name, valid_from, valid_until, is_active)
            VALUES (?, ?, ?, ?, TRUE)
            ON DUPLICATE KEY UPDATE
                id = LAST_INSERT_ID(id),
                holder_name = VALUES(holder_name),
                is_active = TRUE
            """;

    private static final String DEACTIVATE_PASS_SQL = """
            UPDATE monthly_passes
            SET is_active = FALSE
            WHERE license_plate = ? AND is_active = TRUE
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
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to verify monthly pass for " + licensePlate, sqlException);
        }
    }

    @Override
    public List<MonthlyPass> findAllOrdered() {
        List<MonthlyPass> monthlyPasses = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ALL_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                monthlyPasses.add(mapRow(resultSet));
            }
            return monthlyPasses;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to list monthly passes", sqlException);
        }
    }

    @Override
    public List<MonthlyPass> findActiveByPlateForUpdate(Connection connection, String licensePlate) {
        List<MonthlyPass> passes = new ArrayList<>();
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(FIND_ACTIVE_FOR_PLATE_FOR_UPDATE_SQL)) {
            preparedStatement.setString(1, licensePlate);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                while (resultSet.next()) {
                    passes.add(mapRow(resultSet));
                }
                return passes;
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to lock monthly passes for " + licensePlate, sqlException);
        }
    }

    @Override
    public MonthlyPass upsertPass(
            Connection connection,
            String licensePlate,
            String holderName,
            LocalDate validFrom,
            LocalDate validUntil
    ) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(UPSERT_PASS_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setString(1, licensePlate);
            preparedStatement.setString(2, holderName);
            preparedStatement.setDate(3, Date.valueOf(validFrom));
            preparedStatement.setDate(4, Date.valueOf(validUntil));
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return new MonthlyPass(
                            generatedKeys.getLong(1),
                            licensePlate,
                            holderName,
                            validFrom,
                            validUntil,
                            true
                    );
                }
                throw new DatabaseException("Upserting monthly pass did not return generated id", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to save monthly pass for " + licensePlate, sqlException);
        }
    }

    @Override
    public boolean deactivateByPlate(Connection connection, String licensePlate) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(DEACTIVATE_PASS_SQL)) {
            preparedStatement.setString(1, licensePlate);
            return preparedStatement.executeUpdate() > 0;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to deactivate monthly pass for " + licensePlate, sqlException);
        }
    }

    private MonthlyPass mapRow(ResultSet resultSet) throws SQLException {
        return new MonthlyPass(
                resultSet.getLong("id"),
                resultSet.getString("license_plate"),
                resultSet.getString("holder_name"),
                resultSet.getDate("valid_from").toLocalDate(),
                resultSet.getDate("valid_until").toLocalDate(),
                resultSet.getBoolean("is_active")
        );
    }
}
