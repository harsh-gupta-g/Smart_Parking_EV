package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.enums.RateType;
import com.smartparking.model.enums.SpotType;
import com.smartparking.model.enums.TicketStatus;
import com.smartparking.model.enums.VehicleType;
import com.smartparking.repository.ParkingTicketRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcParkingTicketRepository implements ParkingTicketRepository {

    private static final DateTimeFormatter TICKET_DATE_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;

    private static final String BASE_SELECT_SQL = """
            SELECT ticket.id, ticket.ticket_code, ticket.vehicle_id, vehicle.license_plate, vehicle.vehicle_type,
                   ticket.spot_id, spot.spot_code, spot.spot_type, floor.floor_number,
                   ticket.billed_rate_type, ticket.surge_multiplier, ticket.pass_applied,
                   ticket.entry_time, ticket.exit_time, ticket.status, ticket.created_by_user_id
            FROM parking_tickets ticket
            JOIN vehicles vehicle ON ticket.vehicle_id = vehicle.id
            JOIN parking_spots spot ON ticket.spot_id = spot.id
            JOIN floors floor ON spot.floor_id = floor.id
            """;

    private static final String FIND_ACTIVE_BY_PLATE_SQL =
            BASE_SELECT_SQL + " WHERE ticket.status = 'ACTIVE' AND vehicle.license_plate = ?";

    private static final String FIND_ACTIVE_BY_CODE_OR_PLATE_SQL =
            BASE_SELECT_SQL + " WHERE ticket.status = 'ACTIVE' AND (ticket.ticket_code = ? OR vehicle.license_plate = ?)";

    private static final String FIND_ACTIVE_BY_CODE_OR_PLATE_FOR_UPDATE_SQL =
            FIND_ACTIVE_BY_CODE_OR_PLATE_SQL + " FOR UPDATE";

    private static final String FIND_ALL_ACTIVE_SQL =
            BASE_SELECT_SQL + " WHERE ticket.status = 'ACTIVE' ORDER BY ticket.entry_time ASC";

    private static final String MAX_CODE_FOR_DATE_SQL = """
            SELECT MAX(ticket_code)
            FROM parking_tickets
            WHERE ticket_code LIKE ?
            FOR UPDATE
            """;

    private static final String INSERT_TICKET_SQL = """
            INSERT INTO parking_tickets (
                ticket_code, vehicle_id, spot_id, billed_rate_type,
                surge_multiplier, pass_applied, entry_time, status, created_by_user_id
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String MARK_COMPLETED_SQL = """
            UPDATE parking_tickets
            SET status = 'COMPLETED', exit_time = ?
            WHERE id = ? AND status = 'ACTIVE'
            """;

    private static final String UPDATE_SPOT_AND_RATE_SQL = """
            UPDATE parking_tickets
            SET spot_id = ?, billed_rate_type = ?
            WHERE id = ? AND status = 'ACTIVE'
            """;

    @Override
    public Optional<ParkingTicket> findActiveByPlate(String licensePlate) {
        try (Connection connection = DatabaseConnection.getConnection()) {
            return findActiveByPlate(connection, licensePlate);
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to check active ticket for plate " + licensePlate, sqlException);
        }
    }

    @Override
    public Optional<ParkingTicket> findActiveByPlate(Connection connection, String licensePlate) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(FIND_ACTIVE_BY_PLATE_SQL)) {
            preparedStatement.setString(1, licensePlate);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to check active ticket for plate " + licensePlate, sqlException);
        }
    }

    @Override
    public Optional<ParkingTicket> findActiveByCodeOrPlate(String ticketCodeOrPlate) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ACTIVE_BY_CODE_OR_PLATE_SQL)) {
            preparedStatement.setString(1, ticketCodeOrPlate);
            preparedStatement.setString(2, ticketCodeOrPlate);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to find active ticket for " + ticketCodeOrPlate, sqlException);
        }
    }

    @Override
    public Optional<ParkingTicket> findActiveByCodeOrPlateForUpdate(Connection connection, String ticketCodeOrPlate) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(FIND_ACTIVE_BY_CODE_OR_PLATE_FOR_UPDATE_SQL)) {
            preparedStatement.setString(1, ticketCodeOrPlate);
            preparedStatement.setString(2, ticketCodeOrPlate);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to lock active ticket for " + ticketCodeOrPlate, sqlException);
        }
    }

    @Override
    public List<ParkingTicket> findAllActive() {
        List<ParkingTicket> activeTickets = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_ALL_ACTIVE_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                activeTickets.add(mapRow(resultSet));
            }
            return activeTickets;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to list active parking tickets", sqlException);
        }
    }

    @Override
    public String generateNextTicketCode(Connection connection, LocalDate entryDate) {
        String codePrefix = "TKT-" + entryDate.format(TICKET_DATE_FORMATTER) + "-";
        try (PreparedStatement preparedStatement = connection.prepareStatement(MAX_CODE_FOR_DATE_SQL)) {
            preparedStatement.setString(1, codePrefix + "%");
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                int nextSequence = 1;
                if (resultSet.next()) {
                    String maxTicketCode = resultSet.getString(1);
                    if (maxTicketCode != null && maxTicketCode.startsWith(codePrefix)) {
                        String sequenceSuffix = maxTicketCode.substring(codePrefix.length());
                        nextSequence = Integer.parseInt(sequenceSuffix) + 1;
                    }
                }
                return String.format("%s%04d", codePrefix, nextSequence);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to generate ticket code", sqlException);
        }
    }

    @Override
    public ParkingTicket save(Connection connection, ParkingTicket ticketDraft) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(INSERT_TICKET_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setString(1, ticketDraft.getTicketCode());
            preparedStatement.setLong(2, ticketDraft.getVehicleId());
            preparedStatement.setLong(3, ticketDraft.getSpotId());
            preparedStatement.setString(4, ticketDraft.getBilledRateType().name());
            preparedStatement.setBigDecimal(5, ticketDraft.getSurgeMultiplier());
            preparedStatement.setBoolean(6, ticketDraft.isPassApplied());
            preparedStatement.setTimestamp(7, Timestamp.valueOf(ticketDraft.getEntryTime()));
            preparedStatement.setString(8, ticketDraft.getStatus().name());
            preparedStatement.setLong(9, ticketDraft.getCreatedByUserId());
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return new ParkingTicket(
                            generatedKeys.getLong(1),
                            ticketDraft.getTicketCode(),
                            ticketDraft.getVehicleId(),
                            ticketDraft.getLicensePlate(),
                            ticketDraft.getVehicleType(),
                            ticketDraft.getSpotId(),
                            ticketDraft.getSpotCode(),
                            ticketDraft.getSpotType(),
                            ticketDraft.getFloorNumber(),
                            ticketDraft.getBilledRateType(),
                            ticketDraft.getSurgeMultiplier(),
                            ticketDraft.isPassApplied(),
                            ticketDraft.getEntryTime(),
                            null,
                            ticketDraft.getStatus(),
                            ticketDraft.getCreatedByUserId()
                    );
                }
                throw new DatabaseException("Inserting ticket did not return generated id", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to create parking ticket", sqlException);
        }
    }

    @Override
    public void markCompleted(Connection connection, long ticketId, LocalDateTime exitTime) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(MARK_COMPLETED_SQL)) {
            preparedStatement.setTimestamp(1, Timestamp.valueOf(exitTime));
            preparedStatement.setLong(2, ticketId);
            int updatedRows = preparedStatement.executeUpdate();
            if (updatedRows != 1) {
                throw new DatabaseException("Ticket " + ticketId + " was not active when completing checkout", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to complete ticket " + ticketId, sqlException);
        }
    }

    @Override
    public void updateSpotAndRate(Connection connection, long ticketId, long newSpotId, RateType newRateType) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(UPDATE_SPOT_AND_RATE_SQL)) {
            preparedStatement.setLong(1, newSpotId);
            preparedStatement.setString(2, newRateType.name());
            preparedStatement.setLong(3, ticketId);
            int updatedRows = preparedStatement.executeUpdate();
            if (updatedRows != 1) {
                throw new DatabaseException("Ticket " + ticketId + " was not active when relocating", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to relocate ticket " + ticketId, sqlException);
        }
    }

    private ParkingTicket mapRow(ResultSet resultSet) throws SQLException {
        Timestamp exitTimestamp = resultSet.getTimestamp("exit_time");
        return new ParkingTicket(
                resultSet.getLong("id"),
                resultSet.getString("ticket_code"),
                resultSet.getLong("vehicle_id"),
                resultSet.getString("license_plate"),
                VehicleType.valueOf(resultSet.getString("vehicle_type")),
                resultSet.getLong("spot_id"),
                resultSet.getString("spot_code"),
                SpotType.valueOf(resultSet.getString("spot_type")),
                resultSet.getInt("floor_number"),
                RateType.valueOf(resultSet.getString("billed_rate_type")),
                resultSet.getBigDecimal("surge_multiplier"),
                resultSet.getBoolean("pass_applied"),
                resultSet.getTimestamp("entry_time").toLocalDateTime(),
                exitTimestamp != null ? exitTimestamp.toLocalDateTime() : null,
                TicketStatus.valueOf(resultSet.getString("status")),
                resultSet.getLong("created_by_user_id")
        );
    }
}
