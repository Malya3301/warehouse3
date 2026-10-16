package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Brand;
import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.Gender;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BrandRepository extends JpaRepository<Brand, Long> {
    List<Brand> findByArchivedFalse();

    List<Brand> findByArchivedFalseOrderByName();
}