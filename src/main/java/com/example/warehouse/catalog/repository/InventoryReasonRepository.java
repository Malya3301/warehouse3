package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.InventoryReason;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InventoryReasonRepository extends JpaRepository<InventoryReason, Long> {
    List<InventoryReason> findByActiveTrueOrderByName();
}
