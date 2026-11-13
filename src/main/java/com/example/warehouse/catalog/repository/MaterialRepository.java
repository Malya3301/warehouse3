package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Material;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MaterialRepository extends JpaRepository<Material, Long> {
    List<Material> findByArchivedFalseOrderByName();

        List<Material> findByArchivedFalseOrderByNameAsc();

}