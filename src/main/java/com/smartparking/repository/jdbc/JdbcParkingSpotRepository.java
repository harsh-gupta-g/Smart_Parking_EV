package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.ParkingSpot;
import com.smartparking.model.ParkingSpotFactory;
import com.smartparking.model.enums.SpotStatus;
import com.smartparking.model.enums.SpotType;
import com.smartparking.repository.ParkingSpotRepository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcParkingSpotRepository implements ParkingSpotRepository {

    private static final String BASE_SELECT_SQL = """
            SELECT spot.id, spot.floor_id, floor.floor_number, spot.spot_code, spot.spot_type, spot.status, spot.charger_kw
            FROM parking_spots spot
            JOIN floors floor ON spot.floor_id = floor.id
            """;

    private static final String FIND_ALL_SQL = BASE_SELECT_SQL + " ORDER BY floor.floor_number ASC, spot.spot_code ASC";

    private static final String FIND_BY_CODE_SQL = BASE_SELECT_SQL + " WHERE spot.spot_code = ?";

    private static final String FIND_BY_CODE_FOR_UPDATE_SQL = BASE_SELECT_SQL + " WHERE spot.spot_code = ? FOR UPDATE";

    private static final String FIND_BY_ID_FOR_UPDATE_SQL = BASE_SELECT_SQL + " WHERE spot.id = ? FOR UPDATE";

    private static final String INSERT_SQL = """
            INSERT INTO parking_spots (floor_id, spot_code, spot_type, status, charger_kw)
            VALUES (?, ?, ?, 'AVAILABLE', ?)
            """;

    private static final String UPDATE_STATUS_SQL = """
            UPDATE parking_spots
            SET status = ?
            WHERE id = ?
            """;

    @Override
    public List<ParkingSpot> findAllOrdered() {
        try (Connection connection = DatabaseConnection.getConnection()) {
            return findAllOrdered(connection);
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to fetch parking spots", sqlException);
        }
    }

    @Override
    public List<ParkingSpot> findAllOrdered(Connection connection) {
        List<ParkingSpot> spots = new ArrayList<>();
        try (PreparedStatement preparedStatement = connection.prepareStatement(FIND_ALL_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                spots.add(mapRow(resultSet));
            }
            return spots;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to fetch parking spots", sqlException);
        }
    }

    @Override
    public Optional<ParkingSpot> findBySpotCode(String spotCode) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(FIND_BY_CODE_SQL)) {
            preparedStatement.setString(1, spotCode);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapRow(resultSet));
                }
                return Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to look up spot " + spotCode, sqlException);
        }
    }

    @Override
    public Optional<ParkingSpot> findBySpotCodeForUpdate(Connection connection, String spotCode) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(FIND_BY_CODE_FOR_UPDATE_SQL)) {
            preparedStatement.setString(1, spotCode);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapRow(resultSet));
                }
                return Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to lock spot " + spotCode, sqlException);
        }
    }

    @Override
    public Optional<ParkingSpot> findByIdForUpdate(Connection connection, long spotId) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(FIND_BY_ID_FOR_UPDATE_SQL)) {
            preparedStatement.setLong(1, spotId);
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapRow(resultSet));
                }
                return Optional.empty();
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to lock spot id " + spotId, sqlException);
        }
    }

    @Override
    public ParkingSpot save(
            Connection connection,
            long floorId,
            int floorNumber,
            String spotCode,
            SpotType spotType,
            BigDecimal chargerKw
    ) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(INSERT_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setLong(1, floorId);
            preparedStatement.setString(2, spotCode);
            preparedStatement.setString(3, spotType.name());
            if (chargerKw != null) {
                preparedStatement.setBigDecimal(4, chargerKw);
            } else {
                preparedStatement.setNull(4, Types.DECIMAL);
            }
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return ParkingSpotFactory.create(
                            generatedKeys.getLong(1),
                            floorId,
                            floorNumber,
                            spotCode,
                            spotType,
                            SpotStatus.AVAILABLE,
                            chargerKw
                    );
                }
                throw new DatabaseException("Inserting spot did not return generated key", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to save spot " + spotCode, sqlException);
        }
    }

    @Override
    public void updateStatus(Connection connection, long spotId, SpotStatus newStatus) {
        try (PreparedStatement preparedStatement = connection.prepareStatement(UPDATE_STATUS_SQL)) {
            preparedStatement.setString(1, newStatus.name());
            preparedStatement.setLong(2, spotId);
            preparedStatement.executeUpdate();
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to update status for spot id " + spotId, sqlException);
        }
    }

    private ParkingSpot mapRow(ResultSet resultSet) throws SQLException {
        return ParkingSpotFactory.create(
                resultSet.getLong("id"),
                resultSet.getLong("floor_id"),
                resultSet.getInt("floor_number"),
                resultSet.getString("spot_code"),
                SpotType.valueOf(resultSet.getString("spot_type")),
                SpotStatus.valueOf(resultSet.getString("status")),
                resultSet.getBigDecimal("charger_kw")
        );
    }
}
