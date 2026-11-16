package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.AccessoryMaterial;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AccessoryMaterialRepository extends JpaRepository<AccessoryMaterial, Long> {
    List<AccessoryMaterial> findByArchivedFalseOrderByName();
    Optional<AccessoryMaterial> findByNameIgnoreCase(String name);
}