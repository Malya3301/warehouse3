package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Location;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface LocationRepository extends JpaRepository<Location, Long> {
    Optional<Location> findByBarcode(String barcode);

    List<Location> findByWarehouseIdAndArchivedFalseOrderByCode(Long warehouseId);

    List<Location> findByWarehouseIdAndTypeAndArchivedFalse(Long warehouseId, String type);

    Optional<Location> findByWarehouseIdAndRackCodeAndShelfNumberAndCellNumber(
            Long warehouseId, String rackCode, Integer shelfNumber, Integer cellNumber);

    @Query("SELECT DISTINCT l.rackCode FROM Location l WHERE l.warehouse.id = :warehouseId AND l.type = 'SHELF' AND l.archived = false AND l.rackCode IS NOT NULL ORDER BY l.rackCode")
    List<String> findDistinctRackCodesByWarehouseId(@Param("warehouseId") Long warehouseId);

    @Query("SELECT DISTINCT l.shelfNumber FROM Location l WHERE l.warehouse.id = :warehouseId AND l.rackCode = :rackCode AND l.type = 'SHELF' AND l.archived = false ORDER BY l.shelfNumber")
    List<Integer> findDistinctShelfNumbersByWarehouseAndRack(@Param("warehouseId") Long warehouseId, @Param("rackCode") String rackCode);

    @Query("SELECT l FROM Location l WHERE l.warehouse.id = :warehouseId " +
            "AND l.rackCode = :rackCode AND l.shelfNumber = :shelfNumber " +
            "AND l.cellNumber BETWEEN 1 AND 6 AND l.archived = false " +
            "ORDER BY l.cellNumber")
    List<Location> findByWarehouseAndRackAndShelf(
            @Param("warehouseId") Long warehouseId,
            @Param("rackCode") String rackCode,
            @Param("shelfNumber") Integer shelfNumber);

    @Query("SELECT l FROM Location l LEFT JOIN Stock s ON l.id = s.location.id " +
            "WHERE l.warehouse.id = :warehouseId AND l.type = 'SHELF' " +
            "AND l.archived = false AND s.id IS NULL " +
            "ORDER BY l.rackCode, l.shelfNumber, l.cellNumber")
    List<Location> findEmptyCellsByWarehouse(@Param("warehouseId") Long warehouseId);
}