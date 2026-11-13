package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.ColorFinish;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ColorFinishRepository extends JpaRepository<ColorFinish, Long> {
    Optional<ColorFinish> findFirstByDefaultFinishTrueAndActiveTrue();
    List<ColorFinish> findByActiveTrueOrderBySortOrderAscNameAsc();


    Optional<ColorFinish> findByNameIgnoreCase(String s);
}
