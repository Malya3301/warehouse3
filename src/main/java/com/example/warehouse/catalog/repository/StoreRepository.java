package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Store;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StoreRepository extends JpaRepository<Store, Long> {
    List<Store> findAllByOrderByName();
}