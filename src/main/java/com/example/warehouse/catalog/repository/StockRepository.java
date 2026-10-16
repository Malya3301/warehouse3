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

    List<Stock> findByVariantId(Long variantId);

    @Query("SELECT s FROM Stock s JOIN s.location l WHERE s.variant.id = :variantId AND l.type != 'SUITCASE' AND s.qty > 0 ORDER BY l.code")
    List<Stock> findAvailableByVariantId(@Param("variantId") Long variantId);

    @Query("SELECT COALESCE(SUM(s.qty), 0) FROM Stock s WHERE s.variant.id = :variantId")
    int sumTotalQtyByVariantId(@Param("variantId") Long variantId);

    @Modifying
    @Transactional
    void deleteByLocationId(Long locationId);

    @Query("SELECT COALESCE(SUM(s.qty), 0) FROM Stock s JOIN s.location l WHERE s.variant.id = :variantId AND l.type != 'SUITCASE'")
    int sumAvailableQtyByVariantId(@Param("variantId") Long variantId);

    @Modifying
    @Query(value = """
        INSERT INTO stock (variant_id, location_id, qty) 
        VALUES (:variantId, :locationId, :delta)
        ON CONFLICT (variant_id, location_id) 
        DO UPDATE SET qty = stock.qty + EXCLUDED.qty
        """, nativeQuery = true)
    void upsertQty(@Param("variantId") Long variantId, @Param("locationId") Long locationId, @Param("delta") int delta);

    @Query("SELECT s FROM Stock s WHERE s.qty > 0")
    List<Stock> findAllWithPositiveQty();
}