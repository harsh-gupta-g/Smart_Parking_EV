package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.ConsoleAlert;
import com.smartparking.model.enums.AlertType;
import com.smartparking.repository.AlertRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class JdbcAlertRepository implements AlertRepository {

    private static final String IDLE_ALERTS_SQL = """
            SELECT ticket.ticket_code,
                   spot.spot_code,
                   vehicle.license_plate,
                   TIMESTAMPDIFF(MINUTE, session.end_time, NOW()) - ? AS idle_minutes_past_grace
            FROM parking_tickets ticket
            JOIN vehicles vehicle ON ticket.vehicle_id = vehicle.id
            JOIN parking_spots spot ON ticket.spot_id = spot.id
            JOIN ev_charging_sessions session ON session.ticket_id = ticket.id
            WHERE ticket.status = 'ACTIVE'
              AND spot.spot_type = 'EV_CHARGING'
              AND session.spot_id = ticket.spot_id
              AND session.status = 'STOPPED'
              AND session.id = (
                  SELECT MAX(latest_session.id)
                  FROM ev_charging_sessions latest_session
                  WHERE latest_session.ticket_id = ticket.id AND latest_session.status = 'STOPPED'
              )
              AND NOT EXISTS (
                  SELECT 1 FROM ev_charging_sessions active_session
                  WHERE active_session.ticket_id = ticket.id AND active_session.status = 'CHARGING'
              )
              AND TIMESTAMPDIFF(MINUTE, session.end_time, NOW()) > ?
            ORDER BY idle_minutes_past_grace DESC
            """;

    private static final String WAITLIST_READY_SQL = """
            SELECT ticket.ticket_code,
                   vehicle.license_plate,
                   current_spot.spot_code AS staging_spot,
                   (
                       SELECT ev_spot.spot_code
                       FROM parking_spots ev_spot
                       JOIN floors floor ON ev_spot.floor_id = floor.id
                       WHERE ev_spot.spot_type = 'EV_CHARGING' AND ev_spot.status = 'AVAILABLE'
                       ORDER BY floor.floor_number ASC, ev_spot.spot_code ASC
                       LIMIT 1
                   ) AS free_ev_spot
            FROM ev_waitlist waitlist
            JOIN parking_tickets ticket ON waitlist.ticket_id = ticket.id
            JOIN vehicles vehicle ON ticket.vehicle_id = vehicle.id
            JOIN parking_spots current_spot ON ticket.spot_id = current_spot.id
            WHERE waitlist.status = 'WAITING'
              AND ticket.status = 'ACTIVE'
            HAVING free_ev_spot IS NOT NULL
            ORDER BY waitlist.queued_at ASC, waitlist.id ASC
            LIMIT 1
            """;

    private static final String CHARGING_SPOTS_SQL = """
            SELECT spot.spot_code
            FROM parking_tickets ticket
            JOIN parking_spots spot ON ticket.spot_id = spot.id
            JOIN ev_charging_sessions session ON session.ticket_id = ticket.id
            WHERE ticket.status = 'ACTIVE'
              AND session.spot_id = ticket.spot_id
              AND session.status = 'CHARGING'
            """;

    private static final String STAGING_SPOTS_SQL = """
            SELECT spot.spot_code
            FROM ev_waitlist waitlist
            JOIN parking_tickets ticket ON waitlist.ticket_id = ticket.id
            JOIN parking_spots spot ON ticket.spot_id = spot.id
            WHERE waitlist.status = 'WAITING'
              AND ticket.status = 'ACTIVE'
            """;

    @Override
    public List<ConsoleAlert> findIdleOverstayAlerts(int graceMinutes) {
        List<ConsoleAlert> idleAlerts = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(IDLE_ALERTS_SQL)) {
            preparedStatement.setInt(1, graceMinutes);
            preparedStatement.setInt(2, graceMinutes);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                while (resultSet.next()) {
                    String ticketCode = resultSet.getString("ticket_code");
                    String spotCode = resultSet.getString("spot_code");
                    String licensePlate = resultSet.getString("license_plate");
                    long idleMinutes = resultSet.getLong("idle_minutes_past_grace");
                    String alertMessage = String.format(
                            "%s (%s) idle %dm past grace",
                            spotCode, licensePlate, idleMinutes
                    );
                    idleAlerts.add(new ConsoleAlert(
                            AlertType.EV_IDLE_OVERSTAY,
                            "[!]",
                            alertMessage,
                            ticketCode,
                            spotCode,
                            null
                    ));
                }
            }
            return idleAlerts;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to query EV idle alerts", sqlException);
        }
    }

    @Override
    public Optional<ConsoleAlert> findReadyWaitlistAlert() {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(WAITLIST_READY_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            if (resultSet.next()) {
                String ticketCode = resultSet.getString("ticket_code");
                String licensePlate = resultSet.getString("license_plate");
                String stagingSpot = resultSet.getString("staging_spot");
                String freeEvSpot = resultSet.getString("free_ev_spot");
                String alertMessage = String.format(
                        "Move %s (%s) -> %s",
                        licensePlate, stagingSpot, freeEvSpot
                );
                return Optional.of(new ConsoleAlert(
                        AlertType.EV_WAITLIST_READY,
                        "[Q]",
                        alertMessage,
                        ticketCode,
                        stagingSpot,
                        freeEvSpot
                ));
            }
            return Optional.empty();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to query EV waitlist ready alert", sqlException);
        }
    }

    @Override
    public Set<String> findChargingSpotCodes() {
        return querySpotCodes(CHARGING_SPOTS_SQL);
    }

    @Override
    public Set<String> findIdleAlertSpotCodes(int graceMinutes) {
        Set<String> idleSpotCodes = new HashSet<>();
        for (ConsoleAlert alert : findIdleOverstayAlerts(graceMinutes)) {
            if (alert.sourceSpotCode() != null) {
                idleSpotCodes.add(alert.sourceSpotCode());
            }
        }
        return idleSpotCodes;
    }

    @Override
    public Set<String> findStagingSpotCodes() {
        return querySpotCodes(STAGING_SPOTS_SQL);
    }

    private Set<String> querySpotCodes(String sqlQuery) {
        Set<String> spotCodes = new HashSet<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(sqlQuery);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                spotCodes.add(resultSet.getString("spot_code"));
            }
            return spotCodes;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to query spot status badges", sqlException);
        }
    }
}

