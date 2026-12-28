package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.Floor;
import com.smartparking.repository.FloorRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcFloorRepository implements FloorRepository {

    private static final String FIND_ALL_SQL = """
            SELECT id, floor_number, name, created_at
            FROM floors
            ORDER BY floor_number ASC
            """;

    private static final String FIND_BY_NUMBER_SQL = """
            SELECT id, floor_number, name, created_at
            FROM floors
            WHERE floor_number = ?
            """;

    private static final String INSERT_SQL = """
            INSERT INTO floors (floor_number, name)
            VALUES (?, ?)
            """;

    @Override
    public List<Floor> findAllOrdered() {
        List<Floor> floors = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ALL_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                floors.add(mapRow(resultSet));
            }
            return floors;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to list parking floors", sqlException);
        }
    }

    @Override
    public Optional<Floor> findByFloorNumber(int floorNumber) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_BY_NUMBER_SQL)) {
            preparedStatement.setInt(1, floorNumber);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapRow(resultSet));
                }
                return Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to look up floor " + floorNumber, sqlException);
        }
    }

    @Override
    public Floor save(Connection connection, int floorNumber, String floorName) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(INSERT_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setInt(1, floorNumber);
            preparedStatement.setString(2, floorName);
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return new Floor(generatedKeys.getLong(1), floorNumber, floorName, LocalDateTime.now());
                }
                throw new DatabaseException("Inserting floor did not return generated key", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to insert floor " + floorNumber, sqlException);
        }
    }

    private Floor mapRow(ResultSet resultSet) throws SQLException {
        Timestamp createdTimestamp = resultSet.getTimestamp("created_at");
        LocalDateTime createdAt = createdTimestamp != null ? createdTimestamp.toLocalDateTime() : null;
        return new Floor(
                resultSet.getLong("id"),
                resultSet.getInt("floor_number"),
                resultSet.getString("name"),
                createdAt
        );
    }
}
