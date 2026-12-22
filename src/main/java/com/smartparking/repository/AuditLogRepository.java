package com.smartparking.repository;

import java.sql.Connection;
import java.util.List;

public interface AuditLogRepository {

    void log(
            Connection connection,
            String actorUsername,
            String actionType,
            String entityReference,
            String details
    );

    List<String> findRecentFormatted(int limit);
}
