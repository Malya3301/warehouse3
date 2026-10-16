package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.StoreOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StoreOrderRepository extends JpaRepository<StoreOrder, Long> {
    List<StoreOrder> findByStoreIdOrderByCreatedAtDesc(Long storeId);
    List<StoreOrder> findByRepresentativeIdOrderByCreatedAtDesc(Long representativeId);
    List<StoreOrder> findByCreatedByOrderByCreatedAtDesc(Long createdBy);
    List<StoreOrder> findByStatusOrderByCreatedAtDesc(String status);
}