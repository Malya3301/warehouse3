package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.StoreOrder;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreOrderRepository extends JpaRepository<StoreOrder, Long> {
}