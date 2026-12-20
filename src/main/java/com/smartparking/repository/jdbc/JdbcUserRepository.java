package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.User;
import com.smartparking.model.enums.UserRole;
import com.smartparking.repository.UserRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;

public class JdbcUserRepository implements UserRepository {

    private static final String FIND_BY_USERNAME_SQL = """
            SELECT id, username, password_hash, full_name, role, is_active, created_at
            FROM users
            WHERE username = ?
            """;

    @Override
    public Optional<User> findByUsername(String username) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_BY_USERNAME_SQL)) {
            preparedStatement.setString(1, username);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapRow(resultSet));
                }
                return Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to fetch user by username", sqlException);
        }
    }

    private User mapRow(ResultSet resultSet) throws SQLException {
        Timestamp createdTimestamp = resultSet.getTimestamp("created_at");
        LocalDateTime createdAt = createdTimestamp != null ? createdTimestamp.toLocalDateTime() : null;
        return new User(
                resultSet.getLong("id"),
                resultSet.getString("username"),
                resultSet.getString("password_hash"),
                resultSet.getString("full_name"),
                UserRole.valueOf(resultSet.getString("role")),
                resultSet.getBoolean("is_active"),
                createdAt
        );
    }
}
