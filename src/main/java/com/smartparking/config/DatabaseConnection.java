package com.smartparking.config;

import com.smartparking.exception.DatabaseException;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public final class DatabaseConnection {

    private static final DatabaseConfig DATABASE_CONFIG = DatabaseConfig.load();

    private DatabaseConnection() {
    }

    public static Connection getConnection() {
        try {
            return DriverManager.getConnection(
                    DATABASE_CONFIG.getUrl(),
                    DATABASE_CONFIG.getUsername(),
                    DATABASE_CONFIG.getPassword()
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
