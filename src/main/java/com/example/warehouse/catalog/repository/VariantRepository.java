package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Variant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface VariantRepository extends JpaRepository<Variant, Long> {
    @Query(value = "SELECT id FROM variants WHERE id=:id FOR UPDATE", nativeQuery = true)
    Long lockSampleVariant(@Param("id") long id);

    Optional<Variant> findByBarcode(String barcode);

    @Query("SELECT fm.cost FROM Variant v JOIN v.frameModel fm WHERE v.id = :id AND v.accessory = false")
    BigDecimal findCurrentUnitCost(@Param("id") Long id);
    Optional<Variant> findByFrameModelAndColorsKeyAndSizeLensAndSizeBridgeAndSizeTemple(
            FrameModel model, String colorsKey, int sizeLens, int sizeBridge, int sizeTemple);
    // Было: findByModel_IdAndArchivedFalse
    // Стало:
    List<Variant> findByFrameModel_IdAndArchivedFalse(Long frameModelId);

    /** Сколько активных (не архивных) вариантов у модели — для проверки перед архивацией модели. */
    long countByFrameModel_IdAndArchivedFalse(Long frameModelId);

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

    @Query("SELECT v FROM Variant v JOIN FETCH v.frameModel WHERE v.id = :id")
    Optional<Variant> findByIdWithFrameModel(@Param("id") Long id);

    List<Variant> findByColor(com.example.warehouse.catalog.Color color);

    // ДОБАВИТЬ ЭТОТ МЕТОД для проверки дубликатов при миграции:
    boolean existsByFrameModelAndColorsKeyAndSizeLensAndSizeBridgeAndSizeTemple(
            FrameModel frameModel, String colorsKey, int sizeLens, int sizeBridge, int sizeTemple);


    /** Следующий штрихкод аксессуара из последовательности 4xxxxxxx. */
    @Query(value = "SELECT nextval('accessory_barcode_seq')", nativeQuery = true)
    Long getNextAccessoryBarcodeSeq();

    /** Поиск существующего аксессуара: бренд + тип + составной цвет. */
    Optional<Variant> findByBrand_IdAndAccessoryType_IdAndColorsKey(
            Long brandId, Long accessoryTypeId, String colorsKey);

    boolean existsByAccessoryTypeId(Long accessoryTypeId);
    boolean existsByAccessoryMaterialId(Long accessoryMaterialId);

    /**
     * Проверяет, используется ли цвет в устаревшей колонке color_id таблицы variants.
     */
    boolean existsByColorId(Long colorId);

    List<Variant> findByAccessoryTrueAndArchivedFalse();

    @Query("SELECT v FROM Variant v " +
            "LEFT JOIN FETCH v.frameModel fm " +
            "LEFT JOIN FETCH fm.brand " +
            "LEFT JOIN FETCH v.brand b " +
            "LEFT JOIN FETCH v.accessoryType " +
            "WHERE v.id = :id")
    Optional<Variant> findByIdWithDetails(@Param("id") Long id);

}
