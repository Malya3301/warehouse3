package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.StoreOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface StoreOrderItemRepository extends JpaRepository<StoreOrderItem, Long> {
    List<StoreOrderItem> findByOrderId(Long orderId);

    @Query("SELECT COALESCE(SUM(i.qty), 0) FROM StoreOrderItem i WHERE i.variant.id = :variantId AND i.order.status IN ('DRAFT', 'CONFIRMED')")
    int sumQtyInActiveOrders(@Param("variantId") Long variantId);

    @Query("SELECT i FROM StoreOrderItem i JOIN i.order o WHERE i.variant.id = :variantId AND o.status IN ('DRAFT', 'CONFIRMED')")
    List<StoreOrderItem> findActiveByVariantId(@Param("variantId") Long variantId);
}