package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.InventoryScan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface InventoryScanRepository extends JpaRepository<InventoryScan, Long> {
    @Query("select s from InventoryScan s join fetch s.user left join fetch s.variant v left join fetch v.frameModel " +
            "where s.inventory.id = :inventoryId order by s.createdAt desc, s.id desc")
    List<InventoryScan> findDetails(@Param("inventoryId") Long inventoryId);
    @Query("select s from InventoryScan s where s.inventory.id = :inventoryId and s.location.id = :locationId and s.cancelled = false " +
            "and s.reversesScan is null order by s.createdAt desc, s.id desc")
    List<InventoryScan> findLatestActive(@Param("inventoryId") Long inventoryId, @Param("locationId") Long locationId);

    @Query("select count(s) from InventoryScan s where s.inventory.id = :inventoryId " +
            "and s.location.id = :locationId and s.cancelled = false")
    long countActiveScans(@Param("inventoryId") Long inventoryId, @Param("locationId") Long locationId);
}
