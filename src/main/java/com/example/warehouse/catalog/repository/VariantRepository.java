package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Variant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface VariantRepository extends JpaRepository<Variant, Long> {
    Optional<Variant> findByBarcode(String barcode);
    // Было: findByModel_IdAndArchivedFalse
    // Стало:
    List<Variant> findByFrameModel_IdAndArchivedFalse(Long frameModelId);
    List<Variant> findByArchivedFalse();

    @Query("SELECT v FROM Variant v WHERE v.frameModel = :model AND v.color = :color " +
            "AND v.sizeLens = :sizeLens AND v.sizeBridge = :sizeBridge AND v.sizeTemple = :sizeTemple")
    Optional<Variant> findByFrameModelAndColorAndSize(
            @Param("model") FrameModel model,
            @Param("color") Color color,
            @Param("sizeLens") int sizeLens,
            @Param("sizeBridge") int sizeBridge,
            @Param("sizeTemple") int sizeTemple);
    @Query(value = "SELECT nextval('seq_barcode_variant')", nativeQuery = true)
    Long getNextVariantBarcodeSeq();

    // Добавь этот метод для генерации штрихкодов локаций
    @Query(value = "SELECT nextval('seq_barcode_location')", nativeQuery = true)
    Long getNextLocationBarcodeSeq();

    @Query("SELECT DISTINCT v FROM Variant v " +
            "JOIN FETCH v.frameModel m " +
            "JOIN FETCH m.brand " +
            "JOIN FETCH v.color " +
            "WHERE m.id = :frameModelId AND v.archived = false")
    List<Variant> findByFrameModelIdWithDetails(@Param("frameModelId") Long frameModelId);
}