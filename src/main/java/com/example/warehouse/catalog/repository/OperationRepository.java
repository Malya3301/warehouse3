package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Operation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface OperationRepository extends JpaRepository<Operation, Long> {

    List<Operation> findByUserIdOrderByCreatedAtDesc(Long userId);

    // Получить операции, которые затрагивают конкретный вариант (через Movement)
    @Query("SELECT DISTINCT m.operation FROM Movement m WHERE m.variant.id = :variantId ORDER BY m.operation.createdAt DESC")
    List<Operation> findByVariantIdOrderByCreatedAtDesc(@Param("variantId") Long variantId);

    // Получить операции, которые затрагивают конкретную локацию
    @Query("SELECT DISTINCT m.operation FROM Movement m WHERE m.location.id = :locationId ORDER BY m.operation.createdAt DESC")
    List<Operation> findByLocationIdOrderByCreatedAtDesc(@Param("locationId") Long locationId);
    boolean existsByReversesId(Long operationId);
}
