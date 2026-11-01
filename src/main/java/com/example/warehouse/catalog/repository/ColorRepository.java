package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.ColorComparator;
import com.example.warehouse.catalog.Gender;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ColorRepository extends JpaRepository<Color, Long> {
    default List<Color> findAllByColorOrder() {
        return findAll().stream().sorted(ColorComparator.INSTANCE).toList();
    }
    default List<Color> findByArchivedFalseOrderByName() {
        return findByArchivedFalse().stream().sorted(ColorComparator.INSTANCE).toList();
    }
    List<Color> findByArchivedFalse();

    Optional<Color> findByName(String name);
    Optional<Color> findByCode(String code);
}
