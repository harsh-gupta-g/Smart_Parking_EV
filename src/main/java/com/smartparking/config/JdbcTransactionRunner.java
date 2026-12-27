package com.smartparking.config;

import com.smartparking.exception.DatabaseException;

import java.sql.Connection;
import java.sql.SQLException;

public class JdbcTransactionRunner implements TransactionRunner {

    @Override
    @SuppressWarnings("unchecked")
    public <R, E extends Exception> R inTransaction(TransactionCallback<R, E> callback) throws E {
        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                R result = callback.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException sqlException) {
                rollbackQuietly(connection);
                throw new DatabaseException("Transaction failed: " + sqlException.getMessage(), sqlException);
            } catch (RuntimeException runtimeException) {
                rollbackQuietly(connection);
                throw runtimeException;
            } catch (Exception checkedException) {
                rollbackQuietly(connection);
                throw (E) checkedException;
            } finally {
                resetAutoCommitQuietly(connection);
            }
        } catch (SQLException sqlException) {
            throw new DatabaseException("Transaction failed: " + sqlException.getMessage(), sqlException);
        }
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignoredException) {
        }
    }

    private void resetAutoCommitQuietly(Connection connection) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignoredException) {
        }
    }
}
