package com.smartparking.config;

import java.sql.Connection;
import java.sql.SQLException;

public interface TransactionRunner {

    @FunctionalInterface
    interface TransactionCallback<R, E extends Exception> {
        R execute(Connection connection) throws SQLException, E;
    }

    <R, E extends Exception> R inTransaction(TransactionCallback<R, E> callback) throws E;
}
