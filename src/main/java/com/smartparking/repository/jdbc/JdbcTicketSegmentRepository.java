package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.TariffConfig;
import com.smartparking.model.TicketSpotSegment;
import com.smartparking.model.enums.RateType;
import com.smartparking.repository.TicketSegmentRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class JdbcTicketSegmentRepository implements TicketSegmentRepository {

    private static final String FIND_BY_TICKET_SQL = """
            SELECT id, ticket_id, spot_id, rate_type,
                   base_first_2hrs, extra_per_hour, weekend_flat_rate,
                   start_time, end_time
            FROM ticket_spot_segments
            WHERE ticket_id = ?
            ORDER BY start_time ASC, id ASC
            """;

    private static final String FIND_BY_TICKET_FOR_UPDATE_SQL = FIND_BY_TICKET_SQL + " FOR UPDATE";

    private static final String INSERT_SEGMENT_SQL = """
            INSERT INTO ticket_spot_segments (
                ticket_id, spot_id, rate_type,
                base_first_2hrs, extra_per_hour, weekend_flat_rate,
                start_time, end_time
            ) VALUES (?, ?, ?, ?, ?, ?, ?, NULL)
            """;

    private static final String CLOSE_OPEN_SEGMENTS_SQL = """
            UPDATE ticket_spot_segments
            SET end_time = ?
            WHERE ticket_id = ? AND end_time IS NULL
            """;

    @Override
    public List<TicketSpotSegment> findByTicketId(long ticketId) {
        try (Connection connection = DatabaseConnection.getConnection()) {
            return findByTicketId(connection, ticketId, FIND_BY_TICKET_SQL);
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to fetch spot segments for ticket " + ticketId, sqlException);
        }
    }

    @Override
    public List<TicketSpotSegment> findByTicketIdForUpdate(Connection connection, long ticketId) {
        return findByTicketId(connection, ticketId, FIND_BY_TICKET_FOR_UPDATE_SQL);
    }

    @Override
    public TicketSpotSegment openSegment(
            Connection connection,
            long ticketId,
            long spotId,
            TariffConfig tariffSnapshot,
            LocalDateTime startTime
    ) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(INSERT_SEGMENT_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setLong(1, ticketId);
            preparedStatement.setLong(2, spotId);
            preparedStatement.setString(3, tariffSnapshot.getRateType().name());
            preparedStatement.setBigDecimal(4, tariffSnapshot.getBaseFirst2Hrs());
            preparedStatement.setBigDecimal(5, tariffSnapshot.getExtraPerHour());
            preparedStatement.setBigDecimal(6, tariffSnapshot.getWeekendFlatRate());
            preparedStatement.setTimestamp(7, Timestamp.valueOf(startTime));
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return new TicketSpotSegment(
                            generatedKeys.getLong(1),
                            ticketId,
                            spotId,
                            tariffSnapshot.getRateType(),
                            tariffSnapshot.getBaseFirst2Hrs(),
                            tariffSnapshot.getExtraPerHour(),
                            tariffSnapshot.getWeekendFlatRate(),
                            startTime,
                            null
                    );
                }
                throw new DatabaseException("Inserting spot segment did not return generated id", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to open spot segment for ticket " + ticketId, sqlException);
        }
    }

    @Override
    public void closeOpenSegments(Connection connection, long ticketId, LocalDateTime endTime) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(CLOSE_OPEN_SEGMENTS_SQL)) {
            preparedStatement.setTimestamp(1, Timestamp.valueOf(endTime));
            preparedStatement.setLong(2, ticketId);
            preparedStatement.executeUpdate();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to close open spot segments for ticket " + ticketId, sqlException);
        }
    }

    private List<TicketSpotSegment> findByTicketId(Connection connection, long ticketId, String querySql) {
        List<TicketSpotSegment> segments = new ArrayList<>();
        try (PreparedStatement preparedStatement = connection.prepareStatement(querySql)) {
            preparedStatement.setLong(1, ticketId);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                while (resultSet.next()) {
                    Timestamp endTimestamp = resultSet.getTimestamp("end_time");
                    segments.add(new TicketSpotSegment(
                            resultSet.getLong("id"),
                            resultSet.getLong("ticket_id"),
                            resultSet.getLong("spot_id"),
                            RateType.valueOf(resultSet.getString("rate_type")),
                            resultSet.getBigDecimal("base_first_2hrs"),
                            resultSet.getBigDecimal("extra_per_hour"),
                            resultSet.getBigDecimal("weekend_flat_rate"),
                            resultSet.getTimestamp("start_time").toLocalDateTime(),
                            endTimestamp != null ? endTimestamp.toLocalDateTime() : null
                    ));
                }
                return segments;
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to read spot segments for ticket " + ticketId, sqlException);
        }
    }
}
