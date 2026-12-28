package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.ChargingSession;
import com.smartparking.model.enums.ChargingStatus;
import com.smartparking.repository.ChargingSessionRepository;

import java.math.BigDecimal;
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

public class JdbcChargingSessionRepository implements ChargingSessionRepository {

    private static final String BASE_SELECT_SQL = """
            SELECT session.id, session.ticket_id, session.spot_id, spot.spot_code,
                   session.charger_kw, session.rate_per_kwh, session.start_time, session.end_time,
                   session.kwh_consumed, session.energy_fee, session.idle_minutes_billed,
                   session.idle_fee, session.status
            FROM ev_charging_sessions session
            JOIN parking_spots spot ON session.spot_id = spot.id
            """;

    private static final String FIND_BY_TICKET_SQL =
            BASE_SELECT_SQL + " WHERE session.ticket_id = ? ORDER BY session.id ASC";

    private static final String FIND_BY_TICKET_FOR_UPDATE_SQL =
            FIND_BY_TICKET_SQL + " FOR UPDATE";

    private static final String FIND_ACTIVE_BY_TICKET_FOR_UPDATE_SQL =
            BASE_SELECT_SQL
                    + " WHERE session.ticket_id = ? AND session.status = 'CHARGING'"
                    + " ORDER BY session.id DESC LIMIT 1 FOR UPDATE";

    private static final String INSERT_SESSION_SQL = """
            INSERT INTO ev_charging_sessions (
                ticket_id, spot_id, charger_kw, rate_per_kwh, start_time,
                kwh_consumed, energy_fee, idle_minutes_billed, idle_fee, status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String STOP_SESSION_SQL = """
            UPDATE ev_charging_sessions
            SET end_time = ?, kwh_consumed = ?, energy_fee = ?, status = 'STOPPED'
            WHERE id = ? AND status = 'CHARGING'
            """;

    private static final String UPDATE_IDLE_CHARGES_SQL = """
            UPDATE ev_charging_sessions
            SET idle_minutes_billed = ?, idle_fee = ?
            WHERE id = ?
            """;

    @Override
    public List<ChargingSession> findByTicketId(long ticketId) {
        try (Connection connection = DatabaseConnection.getConnection()) {
            return executeQueryList(connection, FIND_BY_TICKET_SQL, ticketId);
        } catch (SQLException sqlException) {
            throw new DatabaseException(
                    "Failed to fetch charging sessions for ticket " + ticketId,
                    sqlException
            );
        }
    }

    @Override
    public List<ChargingSession> findByTicketIdForUpdate(Connection connection, long ticketId) {
        return executeQueryList(connection, FIND_BY_TICKET_FOR_UPDATE_SQL, ticketId);
    }

    @Override
    public Optional<ChargingSession> findActiveByTicketIdForUpdate(Connection connection, long ticketId) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(FIND_ACTIVE_BY_TICKET_FOR_UPDATE_SQL)) {
            preparedStatement.setLong(1, ticketId);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException(
                    "Failed to lock active charging session for ticket " + ticketId,
                    sqlException
            );
        }
    }

    @Override
    public ChargingSession save(Connection connection, ChargingSession sessionDraft) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(INSERT_SESSION_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setLong(1, sessionDraft.getTicketId());
            preparedStatement.setLong(2, sessionDraft.getSpotId());
            preparedStatement.setBigDecimal(3, sessionDraft.getChargerKw());
            preparedStatement.setBigDecimal(4, sessionDraft.getRatePerKwh());
            preparedStatement.setTimestamp(5, Timestamp.valueOf(sessionDraft.getStartTime()));
            preparedStatement.setBigDecimal(6, sessionDraft.getKwhConsumed());
            preparedStatement.setBigDecimal(7, sessionDraft.getEnergyFee());
            preparedStatement.setInt(8, sessionDraft.getIdleMinutesBilled());
            preparedStatement.setBigDecimal(9, sessionDraft.getIdleFee());
            preparedStatement.setString(10, sessionDraft.getStatus().name());
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return new ChargingSession(
                            generatedKeys.getLong(1),
                            sessionDraft.getTicketId(),
                            sessionDraft.getSpotId(),
                            sessionDraft.getSpotCode(),
                            sessionDraft.getChargerKw(),
                            sessionDraft.getRatePerKwh(),
                            sessionDraft.getStartTime(),
                            null,
                            sessionDraft.getKwhConsumed(),
                            sessionDraft.getEnergyFee(),
                            sessionDraft.getIdleMinutesBilled(),
                            sessionDraft.getIdleFee(),
                            sessionDraft.getStatus()
                    );
                }
                throw new DatabaseException("Inserting charging session did not return generated id", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to start EV charging session", sqlException);
        }
    }

    @Override
    public void stopSession(
            Connection connection,
            long sessionId,
            LocalDateTime endTime,
            BigDecimal kwhConsumed,
            BigDecimal energyFee
    ) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(STOP_SESSION_SQL)) {
            preparedStatement.setTimestamp(1, Timestamp.valueOf(endTime));
            preparedStatement.setBigDecimal(2, kwhConsumed);
            preparedStatement.setBigDecimal(3, energyFee);
            preparedStatement.setLong(4, sessionId);
            int updatedRows = preparedStatement.executeUpdate();
            if (updatedRows != 1) {
                throw new DatabaseException(
                        "Charging session " + sessionId + " was not active when stopping",
                        null
                );
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to stop EV charging session " + sessionId, sqlException);
        }
    }

    @Override
    public void updateIdleCharges(
            Connection connection,
            long sessionId,
            int idleMinutesBilled,
            BigDecimal idleFee
    ) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(UPDATE_IDLE_CHARGES_SQL)) {
            preparedStatement.setInt(1, idleMinutesBilled);
            preparedStatement.setBigDecimal(2, idleFee);
            preparedStatement.setLong(3, sessionId);
            preparedStatement.executeUpdate();
        } catch (SQLException sqlException) {
            throw new DatabaseException(
                    "Failed to update idle charges for session " + sessionId,
                    sqlException
            );
        }
    }

    private List<ChargingSession> executeQueryList(Connection connection, String sqlQuery, long ticketId) {
        List<ChargingSession> chargingSessions = new ArrayList<>();
        try (PreparedStatement preparedStatement = connection.prepareStatement(sqlQuery)) {
            preparedStatement.setLong(1, ticketId);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                while (resultSet.next()) {
                    chargingSessions.add(mapRow(resultSet));
                }
            }
            return chargingSessions;
        } catch (SQLException sqlException) {
            throw new DatabaseException(
                    "Failed to query charging sessions for ticket " + ticketId,
                    sqlException
            );
        }
    }

    private ChargingSession mapRow(ResultSet resultSet) throws SQLException {
        Timestamp endTimestamp = resultSet.getTimestamp("end_time");
        return new ChargingSession(
                resultSet.getLong("id"),
                resultSet.getLong("ticket_id"),
                resultSet.getLong("spot_id"),
                resultSet.getString("spot_code"),
                resultSet.getBigDecimal("charger_kw"),
                resultSet.getBigDecimal("rate_per_kwh"),
                resultSet.getTimestamp("start_time").toLocalDateTime(),
                endTimestamp != null ? endTimestamp.toLocalDateTime() : null,
                resultSet.getBigDecimal("kwh_consumed"),
                resultSet.getBigDecimal("energy_fee"),
                resultSet.getInt("idle_minutes_billed"),
                resultSet.getBigDecimal("idle_fee"),
                ChargingStatus.valueOf(resultSet.getString("status"))
        );
    }
}

