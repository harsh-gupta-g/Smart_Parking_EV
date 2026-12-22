package com.smartparking.repository.jdbc;

import com.smartparking.exception.DatabaseException;
import com.smartparking.model.Payment;
import com.smartparking.repository.PaymentRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;

public class JdbcPaymentRepository implements PaymentRepository {

    private static final String INSERT_PAYMENT_SQL = """
            INSERT INTO payments (
                ticket_id, parking_fee, charging_fee, idle_fee,
                total_amount, payment_method, paid_at, collected_by_user_id
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    @Override
    public Payment save(Connection connection, Payment payment) {
        try (PreparedStatement preparedStatement =
                     connection.prepareStatement(INSERT_PAYMENT_SQL, Statement.RETURN_GENERATED_KEYS)) {
            preparedStatement.setLong(1, payment.getTicketId());
            preparedStatement.setBigDecimal(2, payment.getParkingFee());
            preparedStatement.setBigDecimal(3, payment.getChargingFee());
            preparedStatement.setBigDecimal(4, payment.getIdleFee());
            preparedStatement.setBigDecimal(5, payment.getTotalAmount());
            preparedStatement.setString(6, payment.getPaymentMethod().name());
            preparedStatement.setTimestamp(7, Timestamp.valueOf(payment.getPaidAt()));
            preparedStatement.setLong(8, payment.getCollectedByUserId());
            preparedStatement.executeUpdate();
            try (ResultSet generatedKeys = preparedStatement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return new Payment(
                            generatedKeys.getLong(1),
                            payment.getTicketId(),
                            payment.getParkingFee(),
                            payment.getChargingFee(),
                            payment.getIdleFee(),
                            payment.getTotalAmount(),
                            payment.getPaymentMethod(),
                            payment.getPaidAt(),
                            payment.getCollectedByUserId()
                    );
                }
                throw new DatabaseException("Inserting payment did not return generated id", null);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException(
                    "Failed to record payment for ticket " + payment.getTicketId(),
                    sqlException
            );
        }
    }
}
