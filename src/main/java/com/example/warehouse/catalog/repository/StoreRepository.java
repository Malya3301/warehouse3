package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Store;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StoreRepository extends JpaRepository<Store, Long> {
    List<Store> findAllByOrderByName();

    List<Store> findByArchivedFalseOrderByName();

    Optional<Store> findByNameIgnoreCaseAndArchivedFalse(String name);

    Optional<Store> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndArchivedFalse(String name);

    /**
     * Поиск по тексту (название, адрес, телефон, заметка).
     * Показываются только активные магазины — архив доступен отдельным переключателем.
     */
    @Query("SELECT s FROM Store s WHERE s.archived = false AND (" +
            "LOWER(s.name) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
            "LOWER(COALESCE(s.address, '')) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
            "LOWER(COALESCE(s.phone, '')) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
            "LOWER(COALESCE(s.note, '')) LIKE LOWER(CONCAT('%', :q, '%'))) " +
            "ORDER BY s.name")
    List<Store> searchActive(@Param("q") String q);
}
