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
}