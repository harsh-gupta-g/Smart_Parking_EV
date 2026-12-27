package com.smartparking.repository;

import com.smartparking.model.ParkingTicket;
import com.smartparking.model.enums.RateType;

import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ParkingTicketRepository {

    Optional<ParkingTicket> findActiveByPlate(String licensePlate);

    Optional<ParkingTicket> findActiveByPlate(Connection connection, String licensePlate);

    Optional<ParkingTicket> findActiveByCodeOrPlate(String ticketCodeOrPlate);

    Optional<ParkingTicket> findActiveByCodeOrPlateForUpdate(Connection connection, String ticketCodeOrPlate);

    List<ParkingTicket> findAllActive();

    String generateNextTicketCode(Connection connection, LocalDate entryDate);

    ParkingTicket save(Connection connection, ParkingTicket ticketDraft);

    void markCompleted(Connection connection, long ticketId, LocalDateTime exitTime);

    void updateSpotAndRate(Connection connection, long ticketId, long newSpotId, RateType newRateType);
}
