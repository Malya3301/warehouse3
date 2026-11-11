package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.VariantChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface VariantChangeRepository extends JpaRepository<VariantChange, Long> {
    List<VariantChange> findTop50ByVariantIdOrderByCreatedAtDescIdDesc(Long variantId);

    /**
     * Последние изменения вместе с автором одним запросом.
     * Без join fetch имя пользователя в шаблоне тянулось бы отдельным запросом на каждую строку.
     */
    @Query("select c from VariantChange c join fetch c.user " +
            "where c.variant.id = :variantId order by c.createdAt desc, c.id desc")
    List<VariantChange> findRecentWithUser(@Param("variantId") Long variantId);

    List<VariantChange> findByBatchIdOrderByVariantIdAscIdAsc(String batchId);
    boolean existsByBatchId(String batchId);
}
