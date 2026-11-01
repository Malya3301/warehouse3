package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.InventoryLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface InventoryLineRepository extends JpaRepository<InventoryLine, Long> {
    @Query("select l from InventoryLine l where l.inventory.id = :inventoryId order by l.location.code, l.variant.frameModel.code")
    List<InventoryLine> findByInventoryIdOrderByLocationCodeVariantFrameModelCode(@Param("inventoryId") Long inventoryId);
    List<InventoryLine> findByInventoryId(Long inventoryId);
    Optional<InventoryLine> findByInventoryIdAndLocationIdAndVariantId(Long inventoryId, Long locationId, Long variantId);
    @Query("select l from InventoryLine l join fetch l.variant v join fetch v.frameModel m join fetch m.brand " +
            "left join fetch l.reason where l.inventory.id = :inventoryId order by l.location.code, abs(l.diff) desc")
    List<InventoryLine> findDetails(@Param("inventoryId") Long inventoryId);
    @Query("select count(l) from InventoryLine l where l.inventory.id = :inventoryId and l.diff <> 0")
    long countDifferences(@Param("inventoryId") Long inventoryId);

    @Query("select count(l) from InventoryLine l where l.inventory.id = :inventoryId " +
            "and l.location.id = :locationId and l.expectedQty > 0 " +
            "and l.variant.frameModel.id <> :modelId")
    long countDifferentModelLines(@Param("inventoryId") Long inventoryId,
                                  @Param("locationId") Long locationId,
                                  @Param("modelId") Long modelId);
    List<InventoryLine> findByInventoryIdAndLocationId(Long inventoryId, Long locationId);
}
