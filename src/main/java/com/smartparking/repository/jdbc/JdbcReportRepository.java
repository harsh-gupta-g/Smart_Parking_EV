package com.smartparking.repository.jdbc;

import com.smartparking.config.DatabaseConnection;
import com.smartparking.exception.DatabaseException;
import com.smartparking.model.DailyRevenueReport;
import com.smartparking.model.EvUsageReport;
import com.smartparking.model.SpotTypeUtilization;
import com.smartparking.model.enums.PaymentMethod;
import com.smartparking.model.enums.SpotType;
import com.smartparking.repository.ReportRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class JdbcReportRepository implements ReportRepository {

    private static final String DAILY_REVENUE_TOTALS_SQL = """
            SELECT COUNT(*) AS total_checkouts,
                   COALESCE(SUM(CASE WHEN ticket.pass_applied = TRUE THEN 1 ELSE 0 END), 0) AS pass_checkouts,
                   COALESCE(SUM(payment.parking_fee), 0.00) AS parking_revenue,
                   COALESCE(SUM(payment.charging_fee), 0.00) AS charging_revenue,
                   COALESCE(SUM(payment.idle_fee), 0.00) AS idle_revenue,
                   COALESCE(SUM(payment.total_amount), 0.00) AS grand_total
            FROM payments payment
            JOIN parking_tickets ticket ON payment.ticket_id = ticket.id
            WHERE payment.paid_at >= ? AND payment.paid_at < ?
            """;

    private static final String DAILY_REVENUE_BY_METHOD_SQL = """
            SELECT payment_method, COALESCE(SUM(total_amount), 0.00) AS method_total
            FROM payments
            WHERE paid_at >= ? AND paid_at < ?
            GROUP BY payment_method
            """;

    private static final String EV_USAGE_SQL = """
            SELECT COUNT(*) AS total_sessions,
                   COALESCE(SUM(CASE WHEN status = 'CHARGING' THEN 1 ELSE 0 END), 0) AS active_now,
                   COALESCE(SUM(kwh_consumed), 0.00) AS total_kwh,
                   COALESCE(SUM(energy_fee), 0.00) AS energy_revenue,
                   COALESCE(SUM(idle_minutes_billed), 0) AS idle_minutes,
                   COALESCE(SUM(idle_fee), 0.00) AS idle_revenue
            FROM ev_charging_sessions
            WHERE start_time >= ? AND start_time < ?
            """;

    private static final String WAITLIST_PROMOTIONS_SQL = """
            SELECT COUNT(*) AS promoted_count
            FROM ev_waitlist
            WHERE status = 'PROMOTED' AND promoted_at >= ? AND promoted_at < ?
            """;

    private static final String SPOT_UTILIZATION_SQL = """
            SELECT spot_type,
                   COUNT(*) AS total_spots,
                   COALESCE(SUM(CASE WHEN status = 'AVAILABLE' THEN 1 ELSE 0 END), 0) AS available_spots,
                   COALESCE(SUM(CASE WHEN status = 'OCCUPIED' THEN 1 ELSE 0 END), 0) AS occupied_spots,
                   COALESCE(SUM(CASE WHEN status = 'MAINTENANCE' THEN 1 ELSE 0 END), 0) AS maintenance_spots
            FROM parking_spots
            GROUP BY spot_type
            ORDER BY FIELD(spot_type, 'BIKE', 'COMPACT', 'LARGE', 'EV_CHARGING')
            """;

    @Override
    public DailyRevenueReport getDailyRevenue(LocalDate reportDate) {
        Timestamp startTimestamp = Timestamp.valueOf(reportDate.atStartOfDay());
        Timestamp endTimestamp = Timestamp.valueOf(reportDate.plusDays(1).atStartOfDay());
        Map<PaymentMethod, BigDecimal> totalsByMethod = new EnumMap<>(PaymentMethod.class);
        for (PaymentMethod paymentMethod : PaymentMethod.values()) {
            totalsByMethod.put(paymentMethod, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        }

        try (Connection connection = DatabaseConnection.getConnection()) {
            int totalCheckOuts = 0;
            int passHolderCheckOuts = 0;
            BigDecimal parkingRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            BigDecimal evEnergyRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            BigDecimal evIdleRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            BigDecimal grandTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            try (PreparedStatement preparedStatement = connection.prepareStatement(DAILY_REVENUE_TOTALS_SQL)) {
                preparedStatement.setTimestamp(1, startTimestamp);
                preparedStatement.setTimestamp(2, endTimestamp);
                try (ResultSet resultSet = preparedStatement.executeQuery()) {
                    if (resultSet.next()) {
                        totalCheckOuts = resultSet.getInt("total_checkouts");
                        passHolderCheckOuts = resultSet.getInt("pass_checkouts");
                        parkingRevenue = resultSet.getBigDecimal("parking_revenue").setScale(2, RoundingMode.HALF_UP);
                        evEnergyRevenue = resultSet.getBigDecimal("charging_revenue").setScale(2, RoundingMode.HALF_UP);
                        evIdleRevenue = resultSet.getBigDecimal("idle_revenue").setScale(2, RoundingMode.HALF_UP);
                        grandTotal = resultSet.getBigDecimal("grand_total").setScale(2, RoundingMode.HALF_UP);
                    }
                }
            }

            try (PreparedStatement preparedStatement = connection.prepareStatement(DAILY_REVENUE_BY_METHOD_SQL)) {
                preparedStatement.setTimestamp(1, startTimestamp);
                preparedStatement.setTimestamp(2, endTimestamp);
                try (ResultSet resultSet = preparedStatement.executeQuery()) {
                    while (resultSet.next()) {
                        PaymentMethod paymentMethod = PaymentMethod.valueOf(resultSet.getString("payment_method"));
                        totalsByMethod.put(
                                paymentMethod,
                                resultSet.getBigDecimal("method_total").setScale(2, RoundingMode.HALF_UP)
                        );
                    }
                }
            }

            return new DailyRevenueReport(
                    reportDate,
                    totalCheckOuts,
                    passHolderCheckOuts,
                    parkingRevenue,
                    evEnergyRevenue,
                    evIdleRevenue,
                    grandTotal,
                    totalsByMethod
            );
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to generate daily revenue report", sqlException);
        }
    }

    @Override
    public EvUsageReport getEvUsageReport(LocalDate reportDate) {
        Timestamp startTimestamp = Timestamp.valueOf(reportDate.atStartOfDay());
        Timestamp endTimestamp = Timestamp.valueOf(reportDate.plusDays(1).atStartOfDay());
        try (Connection connection = DatabaseConnection.getConnection()) {
            int totalSessions = 0;
            int activeChargingNow = 0;
            BigDecimal totalKwhDelivered = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            BigDecimal totalEnergyRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            int totalIdleMinutesBilled = 0;
            BigDecimal totalIdleRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            int totalWaitlistPromotions = 0;

            try (PreparedStatement preparedStatement = connection.prepareStatement(EV_USAGE_SQL)) {
                preparedStatement.setTimestamp(1, startTimestamp);
                preparedStatement.setTimestamp(2, endTimestamp);
                try (ResultSet resultSet = preparedStatement.executeQuery()) {
                    if (resultSet.next()) {
                        totalSessions = resultSet.getInt("total_sessions");
                        activeChargingNow = resultSet.getInt("active_now");
                        totalKwhDelivered = resultSet.getBigDecimal("total_kwh").setScale(2, RoundingMode.HALF_UP);
                        totalEnergyRevenue = resultSet.getBigDecimal("energy_revenue").setScale(2, RoundingMode.HALF_UP);
                        totalIdleMinutesBilled = resultSet.getInt("idle_minutes");
                        totalIdleRevenue = resultSet.getBigDecimal("idle_revenue").setScale(2, RoundingMode.HALF_UP);
                    }
                }
            }

            try (PreparedStatement preparedStatement = connection.prepareStatement(WAITLIST_PROMOTIONS_SQL)) {
                preparedStatement.setTimestamp(1, startTimestamp);
                preparedStatement.setTimestamp(2, endTimestamp);
                try (ResultSet resultSet = preparedStatement.executeQuery()) {
                    if (resultSet.next()) {
                        totalWaitlistPromotions = resultSet.getInt("promoted_count");
                    }
                }
            }

            return new EvUsageReport(
                    reportDate,
                    totalSessions,
                    activeChargingNow,
                    totalKwhDelivered,
                    totalEnergyRevenue,
                    totalIdleMinutesBilled,
                    totalIdleRevenue,
                    totalWaitlistPromotions
            );
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to generate EV usage report", sqlException);
        }
    }

    @Override
    public List<SpotTypeUtilization> getSpotUtilizationByType() {
        List<SpotTypeUtilization> utilizationRows = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement(SPOT_UTILIZATION_SQL);
             ResultSet resultSet = preparedStatement.executeQuery()) {
            while (resultSet.next()) {
                utilizationRows.add(new SpotTypeUtilization(
                        SpotType.valueOf(resultSet.getString("spot_type")),
                        resultSet.getInt("total_spots"),
                        resultSet.getInt("available_spots"),
                        resultSet.getInt("occupied_spots"),
                        resultSet.getInt("maintenance_spots")
                ));
            }
            return utilizationRows;
        } catch (SQLException sqlException) {
            throw new DatabaseException("Failed to calculate spot utilization", sqlException);
        }
    }
}
