package com.smartparking.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public final class DatabaseConfig {

    private static final String PROPERTIES_FILE = "db.properties";

    private final String url;
    private final String username;
    private final String password;

    private DatabaseConfig(String url, String username, String password) {
        this.url = url;
        this.username = username;
        this.password = password;
    }

    public static DatabaseConfig load() {
        Properties properties = new Properties();
        try (InputStream inputStream = DatabaseConfig.class.getClassLoader().getResourceAsStream(PROPERTIES_FILE)) {
            if (inputStream != null) {
                properties.load(inputStream);
            }
        } catch (IOException ioException) {
            throw new IllegalStateException("Failed to read " + PROPERTIES_FILE, ioException);
        }

        String url = resolveValue("SMART_PARKING_DB_URL", properties.getProperty("db.url"));
        String username = resolveValue("SMART_PARKING_DB_USER", properties.getProperty("db.username"));
        String password = resolveValue("SMART_PARKING_DB_PASSWORD", properties.getProperty("db.password"));

        if (url == null || url.isBlank() || username == null || username.isBlank()) {
            throw new IllegalStateException(
                    "Database configuration missing. Set db.url and db.username in src/main/resources/db.properties"
            );
        }
        return new DatabaseConfig(url.trim(), username.trim(), password == null ? "" : password);
    }

    private static String resolveValue(String environmentKey, String propertyValue) {
        String environmentValue = System.getenv(environmentKey);
        return (environmentValue != null && !environmentValue.isBlank()) ? environmentValue : propertyValue;
    }

    public String getUrl() {
        return url;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }
}
