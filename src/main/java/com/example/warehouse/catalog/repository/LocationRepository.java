package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.AppUser;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

public interface LocationRepository extends JpaRepository<Location, Long> {

    @Query("""
            SELECT COUNT(l) > 0 FROM Location l
            WHERE l.id = :id AND (l.type = 'SHOWCASE' OR l.warehouse.type = 'SHOWCASE')
            """)
    boolean existsShowcaseLocation(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Location l where l.id in :ids order by l.id")
    List<Location> lockByIds(@Param("ids") List<Long> ids);

    @Query("""
            SELECT l FROM Location l JOIN FETCH l.warehouse w
            WHERE l.archived=false AND l.id<>:source AND
                  (:returning=true OR l.type IN ('SHOWCASE','SUITCASE') OR w.type='SHOWCASE')
            ORDER BY w.name, l.code
            """)
    List<Location> sampleDestinations(@Param("source") long source, @Param("returning") boolean returning);

    Optional<Location> findByBarcode(String barcode);
    @EntityGraph(attributePaths = "responsibleUser")
    List<Location> findByTypeAndArchivedFalseOrderByCode(String type);
    List<Location> findByTypeAndArchivedFalseAndResponsibleUserUsernameOrderByCode(String type, String username);
    boolean existsByRackCodeIgnoreCase(String rackCode);

    @Modifying
    @Query("update Location l set l.responsibleUser = :responsible where l.id = :id and l.type = 'SUITCASE' and l.archived = false")
    int assignSuitcase(@Param("id") Long id, @Param("responsible") AppUser responsible);

    /**
     * Следующий штрихкод ячейки. Sequence start = 2000000 (префикс 2, см. AGENTS.md);
     * диапазон вариантов начинается с 1000000, поэтому коды не пересекаются.
     */
    @Query(value = "SELECT nextval('seq_barcode_location')", nativeQuery = true)
    Long nextBarcodeSequence();

    List<Location> findByWarehouseIdAndArchivedFalseOrderByCode(Long warehouseId);

    List<Location> findByWarehouseIdAndTypeAndArchivedFalseOrderByCode(Long warehouseId, String type);

    List<Location> findByWarehouseIdAndTypeAndArchivedFalse(Long warehouseId, String type);

    Optional<Location> findByWarehouseIdAndRackCodeAndShelfNumberAndCellNumber(
            Long warehouseId, String rackCode, Integer shelfNumber, Integer cellNumber);

    @Query("SELECT DISTINCT l.rackCode FROM Location l WHERE l.warehouse.id = :warehouseId AND l.type = 'SHELF' AND l.archived = false AND l.rackCode IS NOT NULL ORDER BY l.rackCode")
    List<String> findDistinctRackCodesByWarehouseId(@Param("warehouseId") Long warehouseId);

    @Query("SELECT DISTINCT l.shelfNumber FROM Location l WHERE l.warehouse.id = :warehouseId AND l.rackCode = :rackCode AND l.type = 'SHELF' AND l.archived = false ORDER BY l.shelfNumber")
    List<Integer> findDistinctShelfNumbersByWarehouseAndRack(@Param("warehouseId") Long warehouseId, @Param("rackCode") String rackCode);

    @Query("SELECT l FROM Location l WHERE l.warehouse.id = :warehouseId " +
            "AND l.rackCode = :rackCode AND l.shelfNumber = :shelfNumber " +
            "AND l.cellNumber > 0 AND l.archived = false " +
            "ORDER BY l.cellNumber")
    List<Location> findByWarehouseAndRackAndShelf(
            @Param("warehouseId") Long warehouseId,
            @Param("rackCode") String rackCode,
            @Param("shelfNumber") Integer shelfNumber);

}
