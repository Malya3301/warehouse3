package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Stock;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface StockRepository extends JpaRepository<Stock, Long> {
    Optional<Stock> findByVariantIdAndLocationId(Long variantId, Long locationId);

    @Query("""
            SELECT COUNT(s)>0 FROM Stock s WHERE s.variant.id=:variant AND s.qty>0 AND s.location.id<>:source
            AND (s.location.type='SHOWCASE' OR s.location.warehouse.type='SHOWCASE')
            """)
    boolean alreadyOnShowcase(@Param("variant") long variant, @Param("source") long source);

    List<Stock> findByVariantId(Long variantId);

    @Query("SELECT s FROM Stock s JOIN s.location l WHERE s.variant.id = :variantId AND l.type != 'SUITCASE' AND s.qty > 0 ORDER BY l.code")
    List<Stock> findAvailableByVariantId(@Param("variantId") Long variantId);

    // clearAutomatically: как и у updateQtyAtomically — после нативного upsert кеш первого
    // уровня должен быть сброшен, иначе повторное чтение Stock в той же транзакции вернёт
    // устаревшее количество (поймано тестом отмены выгрузки, шаг 7).
    @Modifying(clearAutomatically = true)
    @Query(value = """
        INSERT INTO stock (variant_id, location_id, qty) 
        SELECT :variantId, active.id, :delta FROM
            (SELECT id FROM locations WHERE id=:locationId AND NOT is_archived FOR SHARE) active
        ON CONFLICT (variant_id, location_id) 
        DO UPDATE SET qty = stock.qty + EXCLUDED.qty
        """, nativeQuery = true)
    int upsertQty(@Param("variantId") Long variantId, @Param("locationId") Long locationId, @Param("delta") int delta);

    @Query("SELECT COALESCE(SUM(s.qty), 0) FROM Stock s WHERE s.variant.id = :variantId")
    int sumQtyByVariantId(@Param("variantId") Long variantId);

    @Query("SELECT COALESCE(SUM(s.qty), 0) FROM Stock s WHERE s.location.id = :locationId")
    int sumQtyByLocationId(@Param("locationId") Long locationId);

    @Query("SELECT s FROM Stock s WHERE s.qty > 0")
    List<Stock> findAllWithPositiveQty();

    @Query("SELECT s FROM Stock s WHERE s.location.id = :locationId AND s.qty > 0")
    List<Stock> findPositiveByLocationId(@Param("locationId") Long locationId);

    @Query("SELECT DISTINCT s.variant.id FROM Stock s WHERE s.variant.id IN :variantIds AND s.qty > 0")
    List<Long> findVariantIdsWithPositiveStock(@Param("variantIds") List<Long> variantIds);

    @Query("SELECT DISTINCT s FROM Stock s JOIN FETCH s.variant v " +
            "LEFT JOIN FETCH v.frameModel fm LEFT JOIN FETCH fm.brand " +
            "LEFT JOIN FETCH v.color " +
            "LEFT JOIN FETCH v.brand LEFT JOIN FETCH v.accessoryType LEFT JOIN FETCH v.accessoryMaterial " +
            "LEFT JOIN FETCH v.variantColors vc LEFT JOIN FETCH vc.color LEFT JOIN FETCH vc.finish " +
            "WHERE s.location.id IN :locationIds AND s.qty > 0")
    List<Stock> findPositiveForLocations(@Param("locationIds") List<Long> locationIds);

    @Query("SELECT DISTINCT s FROM Stock s JOIN FETCH s.variant v " +
            "LEFT JOIN FETCH v.frameModel fm LEFT JOIN FETCH fm.brand " +
            "LEFT JOIN FETCH v.color " +
            "LEFT JOIN FETCH v.brand LEFT JOIN FETCH v.accessoryType LEFT JOIN FETCH v.accessoryMaterial " +
            "LEFT JOIN FETCH v.variantColors vc LEFT JOIN FETCH vc.color LEFT JOIN FETCH vc.finish " +
            "WHERE s.location.id = :locationId AND s.qty > 0")
    List<Stock> findPositiveByLocationIdWithVariant(@Param("locationId") Long locationId);

    @Modifying(clearAutomatically = true)
    @Query("UPDATE Stock s SET s.qty = s.qty + :delta WHERE s.variant.id = :variantId AND s.location.id = :locationId AND (s.qty + :delta) >= 0")
    int updateQtyAtomically(@Param("variantId") Long variantId, @Param("locationId") Long locationId, @Param("delta") int delta);

    @Query(value = """
        SELECT COALESCE(s.variant_id, m.variant_id) AS variantId,
               COALESCE(s.location_id, m.location_id) AS locationId,
               COALESCE(s.qty, 0) AS stockQty,
               COALESCE(m.total_delta, 0) AS movementsSum
        FROM stock s
        FULL OUTER JOIN (SELECT variant_id, location_id, SUM(delta) as total_delta FROM movements GROUP BY variant_id, location_id) m
        ON s.variant_id = m.variant_id AND s.location_id = m.location_id
        WHERE COALESCE(s.qty, 0) != COALESCE(m.total_delta, 0)
        """, nativeQuery = true)
    List<StockReconciliationProjection> findDiscrepancies();
}
