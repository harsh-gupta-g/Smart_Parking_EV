package com.smartparking.config;

import com.smartparking.exception.DatabaseException;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;

public final class DatabaseConnection {

    private static volatile DatabaseConfig databaseConfig;

    private DatabaseConnection() {
    }

    public static void configure(DatabaseConfig config) {
        databaseConfig = Objects.requireNonNull(config, "DatabaseConfig must not be null");
    }

    private static DatabaseConfig getDatabaseConfig() {
        DatabaseConfig currentConfig = databaseConfig;
        if (currentConfig == null) {
            synchronized (DatabaseConnection.class) {
                currentConfig = databaseConfig;
                if (currentConfig == null) {
                    try {
                        currentConfig = DatabaseConfig.load();
                    } catch (IllegalStateException illegalStateException) {
                        throw new DatabaseException(illegalStateException.getMessage(), illegalStateException);
                    }
                    databaseConfig = currentConfig;
                }
            }
        }
        return currentConfig;
    }

    public static Connection getConnection() {
        DatabaseConfig activeConfig = getDatabaseConfig();
        try {
            return DriverManager.getConnection(
                    activeConfig.getUrl(),
                    activeConfig.getUsername(),
                    activeConfig.getPassword()
            );
        } catch (SQLException sqlException) {
            throw new DatabaseException("Unable to connect to MySQL database: " + sqlException.getMessage(), sqlException);
        }
    }

    public static void verifyConnection() {
        try (Connection connection = getConnection()) {
            if (!connection.isValid(5)) {
                throw new DatabaseException("MySQL connection validation timed out.", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to verify MySQL connection: " + sqlException.getMessage(), sqlException);
        }
    }
}
