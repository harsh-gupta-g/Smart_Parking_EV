package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.repository.AuditLogRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class JdbcAuditLogRepository implements AuditLogRepository {

    private static final DateTimeFormatter TIMESTAMP_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String INSERT_SQL = """
            INSERT INTO audit_logs (actor_username, action_type, entity_ref, details)
            VALUES (?, ?, ?, ?)
            """;

    private static final String FIND_RECENT_SQL = """
            SELECT created_at, actor_username, action_type, entity_ref, details
            FROM audit_logs
            ORDER BY id DESC
            LIMIT ?
            """;

    @Override
    public void log(
            Connection connection,
            String actorUsername,
            String actionType,
            String entityReference,
            String details
    ) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(INSERT_SQL)) {
            preparedStatement.setString(1, actorUsername);
            preparedStatement.setString(2, actionType);
            preparedStatement.setString(3, entityReference);
            preparedStatement.setString(4, details);
            preparedStatement.executeUpdate();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to record audit log", sqlException);
        }
    }

    @Override
    public List<String> findRecentFormatted(int limit) {
        List<String> logEntries = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_RECENT_SQL)) {
            preparedStatement.setInt(1, Math.max(1, limit));
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                while (resultSet.next()) {
                    Timestamp createdTimestamp = resultSet.getTimestamp("created_at");
                    String formattedTime = createdTimestamp != null
                            ? createdTimestamp.toLocalDateTime().format(TIMESTAMP_FORMATTER)
                            : "-";
                    String details = resultSet.getString("details");
                    logEntries.add(String.format(
                            "[%s] %-10s | %-16s | %-12s | %s",
                            formattedTime,
                            resultSet.getString("actor_username"),
                            resultSet.getString("action_type"),
                            resultSet.getString("entity_ref"),
                            details != null ? details : ""
                    ));
                }
            }
            return logEntries;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to fetch recent audit logs", sqlException);
        }
    }
}
