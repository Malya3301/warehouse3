package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.AccessoryType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AccessoryTypeRepository extends JpaRepository<AccessoryType, Long> {
    List<AccessoryType> findByArchivedFalseOrderByName();
    Optional<AccessoryType> findByNameIgnoreCase(String name);
}