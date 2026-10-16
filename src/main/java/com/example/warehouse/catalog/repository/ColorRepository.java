package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.Gender;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ColorRepository extends JpaRepository<Color, Long> {
    List<Color> findByArchivedFalse();

    List<Color> findByArchivedFalseOrderByName();

    Optional<Color> findByName(String name);
}