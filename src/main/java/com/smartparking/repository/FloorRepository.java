package com.smartparking.repository;

import com.smartparking.model.Floor;

import java.sql.Connection;
import java.util.List;
import java.util.Optional;

public interface FloorRepository {

    List<Floor> findAllOrdered();

    Optional<Floor> findByFloorNumber(int floorNumber);

    Floor save(Connection connection, int floorNumber, String floorName);
}
