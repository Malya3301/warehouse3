package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Shape;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ShapeRepository extends JpaRepository<Shape, Long> {
    List<Shape> findByArchivedFalseOrderByName();
}