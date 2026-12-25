package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.EvWaitlistEntry;
import com.smartparking.model.enums.WaitlistStatus;
import com.smartparking.repository.EvWaitlistRepository;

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

public class JdbcEvWaitlistRepository implements EvWaitlistRepository {

    private static final String BASE_SELECT_SQL = """
            SELECT waitlist.id, waitlist.ticket_id, ticket.ticket_code, vehicle.license_plate,
                   ticket.spot_id AS current_spot_id, spot.spot_code AS current_spot_code,
                   waitlist.queued_at, waitlist.promoted_at, waitlist.status
            FROM ev_waitlist waitlist
            JOIN parking_tickets ticket ON waitlist.ticket_id = ticket.id
            JOIN vehicles vehicle ON ticket.vehicle_id = vehicle.id
            JOIN parking_spots spot ON ticket.spot_id = spot.id
            """;

    private static final String FIND_ALL_WAITING_SQL =
            BASE_SELECT_SQL
                    + " WHERE waitlist.status = 'WAITING' AND ticket.status = 'ACTIVE'"
                    + " ORDER BY waitlist.queued_at ASC, waitlist.id ASC";

    private static final String FIND_HEAD_WAITING_FOR_UPDATE_SQL =
            FIND_ALL_WAITING_SQL + " LIMIT 1 FOR UPDATE";

    private static final String FIND_WAITING_BY_TICKET_FOR_UPDATE_SQL =
            BASE_SELECT_SQL
                    + " WHERE waitlist.ticket_id = ? AND waitlist.status = 'WAITING'"
                    + " AND ticket.status = 'ACTIVE' FOR UPDATE";

    private static final String COUNT_WAITING_SQL = """
            SELECT COUNT(*)
            FROM ev_waitlist waitlist
            JOIN parking_tickets ticket ON waitlist.ticket_id = ticket.id
            WHERE waitlist.status = 'WAITING' AND ticket.status = 'ACTIVE'
            """;

    private static final String INSERT_WAITLIST_SQL = """
            INSERT INTO ev_waitlist (ticket_id, queued_at, status)
            VALUES (?, ?, 'WAITING')
            """;

    private static final String MARK_PROMOTED_SQL = """
            UPDATE ev_waitlist
            SET status = 'PROMOTED', promoted_at = ?
            WHERE id = ? AND status = 'WAITING'
            """;

    private static final String MARK_CANCELLED_BY_TICKET_SQL = """
            UPDATE ev_waitlist
            SET status = 'CANCELLED'
            WHERE ticket_id = ? AND status = 'WAITING'
            """;

    @Override
    public List<EvWaitlistEntry> findAllWaitingOrdered() {
        List<EvWaitlistEntry> waitlistEntries = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ALL_WAITING_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                waitlistEntries.add(mapRow(resultSet));
            }
            return waitlistEntries;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to list EV waitlist", sqlException);
        }
    }

    @Override
    public Optional<EvWaitlistEntry> findHeadWaitingForUpdate(Connection connection) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(FIND_HEAD_WAITING_FOR_UPDATE_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to lock head of EV waitlist", sqlException);
        }
    }

    @Override
    public Optional<EvWaitlistEntry> findWaitingByTicketIdForUpdate(Connection connection, long ticketId) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(FIND_WAITING_BY_TICKET_FOR_UPDATE_SQL)) {
            preparedStatement.setLong(1, ticketId);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to lock waitlist entry for ticket " + ticketId, sqlException);
        }
    }

    @Override
    public int countWaiting(Connection connection) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(COUNT_WAITING_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            return resultSet.next() ? resultSet.getInt(1) : 0;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to count waiting EVs", sqlException);
        }
    }

    @Override
    public EvWaitlistEntry save(
            Connection connection,
            long ticketId,
            String ticketCode,
            String licensePlate,
            long currentSpotId,
            String currentSpotCode,
            LocalDateTime queuedAt
    ) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(INSERT_WAITLIST_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setLong(1, ticketId);
            preparedStatement.setTimestamp(2, Timestamp.valueOf(queuedAt));
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return new EvWaitlistEntry(
                            generatedKeys.getLong(1),
                            ticketId,
                            ticketCode,
                            licensePlate,
                            currentSpotId,
                            currentSpotCode,
                            queuedAt,
                            null,
                            WaitlistStatus.WAITING
                    );
                }
                throw new DatabaseException("Inserting EV waitlist entry did not return generated id", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to enroll ticket " + ticketCode + " in EV waitlist", sqlException);
        }
    }

    @Override
    public void markPromoted(Connection connection, long waitlistId, LocalDateTime promotedAt) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(MARK_PROMOTED_SQL)) {
            preparedStatement.setTimestamp(1, Timestamp.valueOf(promotedAt));
            preparedStatement.setLong(2, waitlistId);
            preparedStatement.executeUpdate();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to mark EV waitlist entry promoted", sqlException);
        }
    }

    @Override
    public void markCancelledByTicketId(Connection connection, long ticketId) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(MARK_CANCELLED_BY_TICKET_SQL)) {
            preparedStatement.setLong(1, ticketId);
            preparedStatement.executeUpdate();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to cancel EV waitlist entry for ticket " + ticketId, sqlException);
        }
    }

    private EvWaitlistEntry mapRow(ResultSet resultSet) throws SQLException {
        Timestamp promotedTimestamp = resultSet.getTimestamp("promoted_at");
        return new EvWaitlistEntry(
                resultSet.getLong("id"),
                resultSet.getLong("ticket_id"),
                resultSet.getString("ticket_code"),
                resultSet.getString("license_plate"),
                resultSet.getLong("current_spot_id"),
                resultSet.getString("current_spot_code"),
                resultSet.getTimestamp("queued_at").toLocalDateTime(),
                promotedTimestamp != null ? promotedTimestamp.toLocalDateTime() : null,
                WaitlistStatus.valueOf(resultSet.getString("status"))
        );
    }
}

