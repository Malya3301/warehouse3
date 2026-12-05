package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Warehouse;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {
    List<Warehouse> findByArchivedFalseOrderByName();
}