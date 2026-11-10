package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.VariantChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VariantChangeRepository extends JpaRepository<VariantChange, Long> {
    List<VariantChange> findTop50ByVariantIdOrderByCreatedAtDescIdDesc(Long variantId);
    List<VariantChange> findByBatchIdOrderByVariantIdAscIdAsc(String batchId);
    boolean existsByBatchId(String batchId);
}
