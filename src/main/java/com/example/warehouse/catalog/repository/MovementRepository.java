package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Movement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface MovementRepository extends JpaRepository<Movement, Long> {
    List<Movement> findByOperationId(Long operationId);

    @Query("SELECT m FROM Movement m WHERE m.variant.id = :variantId ORDER BY m.operation.createdAt DESC")
    List<Movement> findByVariantIdOrderByOperationCreatedAtDesc(@Param("variantId") Long variantId);

    @Query("SELECT m FROM Movement m WHERE m.location.id = :locationId ORDER BY m.operation.createdAt DESC")
    List<Movement> findByLocationIdOrderByOperationCreatedAtDesc(@Param("locationId") Long locationId);

    /**
     * Сводка по операциям одним запросом (без N+1): id операции, число вариантов, сумма списанных штук.
     * Для SHIPMENT дельты отрицательные, поэтому берём -SUM(delta).
     */
    @Query("SELECT m.operation.id, COUNT(DISTINCT m.variant.id), COALESCE(SUM(-m.delta), 0) " +
            "FROM Movement m WHERE m.operation.id IN :operationIds GROUP BY m.operation.id")
    List<Object[]> summarizeByOperationIds(@Param("operationIds") List<Long> operationIds);

    @Query("SELECT DISTINCT m.variant.id FROM Movement m WHERE m.variant.id IN :variantIds")
    List<Long> findVariantIdsWithMovements(@Param("variantIds") List<Long> variantIds);

    boolean existsByVariantId(Long variantId);
}
