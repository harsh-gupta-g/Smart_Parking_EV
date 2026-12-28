package com.smartparking.config;

import java.sql.Connection;
import java.sql.SQLException;

public interface TransactionRunner {

    @FunctionalInterface
    interface TransactionCallback<R, E extends Exception> {
        R execute(Connection connection) throws SQLException, E;
    }

    @FunctionalInterface
    interface DualExceptionCallback<R, E1 extends Exception, E2 extends Exception> {
        R execute(Connection connection) throws SQLException, E1, E2;
    }

    <R, E extends Exception> R inTransaction(TransactionCallback<R, E> callback) throws E;

    @SuppressWarnings("unchecked")
    default <R, E1 extends Exception, E2 extends Exception> R inTransactionWith(
            DualExceptionCallback<R, E1, E2> callback
    ) throws E1, E2 {
        try {
            return inTransaction(callback::execute);
        } catch (RuntimeException runtimeException) {
            throw runtimeException;
        } catch (Exception checkedException) {
            throw (E1) checkedException;
        }
    }
}
