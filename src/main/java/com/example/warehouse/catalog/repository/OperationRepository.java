package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Operation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OperationRepository extends JpaRepository<Operation, Long> {

    Optional<Operation> findByUserIdAndShipmentRequestKey(Long userId, UUID shipmentRequestKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Operation o WHERE o.id = :id")
    Optional<Operation> findByIdForUpdate(@Param("id") Long id);

    List<Operation> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<Operation> findTop5ByTypeOrderByCreatedAtDescIdDesc(String type);

    // Получить операции, которые затрагивают конкретный вариант (через Movement)
    @Query("SELECT DISTINCT m.operation FROM Movement m WHERE m.variant.id = :variantId ORDER BY m.operation.createdAt DESC")
    List<Operation> findByVariantIdOrderByCreatedAtDesc(@Param("variantId") Long variantId);

    boolean existsByStoreId(Long storeId);

    // Получить операции, которые затрагивают конкретную локацию
    @Query("SELECT DISTINCT m.operation FROM Movement m WHERE m.location.id = :locationId ORDER BY m.operation.createdAt DESC")
    List<Operation> findByLocationIdOrderByCreatedAtDesc(@Param("locationId") Long locationId);
    boolean existsByReversesId(Long operationId);

    /** История выгрузок (шаг 7): операции SHIPMENT за период, свежие сверху. */
    @Query("SELECT o FROM Operation o WHERE o.type = 'SHIPMENT' " +
            "AND o.createdAt >= :from AND o.createdAt <= :to " +
            "ORDER BY o.createdAt DESC")
    List<Operation> findShipmentsBetween(@Param("from") Instant from, @Param("to") Instant to);

    /** Отменяющие операции для набора исходных — одним запросом, чтобы не делать N+1. */
    @Query("SELECT o FROM Operation o WHERE o.reverses.id IN :ids")
    List<Operation> findReversalsFor(@Param("ids") List<Long> ids);
}
