package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Brand;
import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.Gender;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface BrandRepository extends JpaRepository<Brand, Long> {
    List<Brand> findByArchivedFalse();

    List<Brand> findByArchivedFalseOrderByName();

    Optional<Brand> findByNameIgnoreCase(String name);
}