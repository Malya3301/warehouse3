package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.InventoryCell;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;

public interface InventoryCellRepository extends JpaRepository<InventoryCell, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from InventoryCell c where c.inventory.id = :inventoryId order by c.location.id")
    List<InventoryCell> lockByInventoryId(@Param("inventoryId") Long inventoryId);

    @Query("select c from InventoryCell c join fetch c.location where c.inventory.id = :inventoryId order by c.location.code")
    List<InventoryCell> findByInventoryIdOrderByLocationCode(@Param("inventoryId") Long inventoryId);
    List<InventoryCell> findByInventoryId(Long inventoryId);
    Optional<InventoryCell> findByInventoryIdAndLocationId(Long inventoryId, Long locationId);
    long countByInventoryIdAndCountedTrueOrInventoryIdAndExcludedTrue(Long inventoryId1, Long inventoryId2);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from InventoryCell c join fetch c.inventory i " +
            "where c.location.id = :locationId and i.status in ('COUNTING','REVIEW')")
    List<InventoryCell> findActiveForLocation(@Param("locationId") Long locationId);

    @Query("select count(c) from InventoryCell c where c.inventory.id = :inventoryId and c.counted = false and c.excluded = false")
    long countPending(@Param("inventoryId") Long inventoryId);

    @Query("select c from InventoryCell c join fetch c.inventory i left join fetch i.startedBy left join fetch i.createdBy " +
            "where c.location.id in :locationIds and i.status in ('COUNTING','REVIEW') order by c.id")
    List<InventoryCell> findActiveForLocations(@Param("locationIds") List<Long> locationIds);
}
