package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.VariantColor;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VariantColorRepository extends JpaRepository<VariantColor, Long> {
    boolean existsByColor_Id(Long colorId);
    boolean existsByFinish_Id(Long finishId);
    boolean existsByColorId(Long colorId);
    boolean existsByFinishId(Long finishId);
}
