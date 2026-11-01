package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Inventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    @Query(value = "SELECT nextval('inventory_number_seq')", nativeQuery = true)
    Long nextNumber();

    @Query("select i from Inventory i join fetch i.createdBy left join fetch i.startedBy left join fetch i.approvedBy order by i.createdAt desc")
    List<Inventory> findAllByOrderByCreatedAtDesc();
    long countByStatus(String status);
}
