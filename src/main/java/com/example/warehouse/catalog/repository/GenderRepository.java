package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Gender;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface GenderRepository extends JpaRepository<Gender, Long> {
    List<Gender> findByArchivedFalseOrderByName();
}