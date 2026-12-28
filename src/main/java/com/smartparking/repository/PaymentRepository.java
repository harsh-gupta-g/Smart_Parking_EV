package com.smartparking.repository;

import com.smartparking.model.Payment;

import java.sql.Connection;

public interface PaymentRepository {

    Payment save(Connection connection, Payment payment);
}
