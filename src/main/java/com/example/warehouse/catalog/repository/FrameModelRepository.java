package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.FrameModel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface FrameModelRepository extends JpaRepository<FrameModel, Long> {
    List<FrameModel> findByBrand_IdAndArchivedFalseOrderByCodeDesc(Long brandId);

    List<FrameModel> findByBrandIdAndArchivedFalseOrderByCode(Long brandId);

    /** Все модели бренда, включая архивные, — для окна раздела «Модели» с переключателем архива. */
    List<FrameModel> findByBrand_IdOrderByCode(Long brandId);

    Optional<FrameModel> findByBrandIdAndCode(Long brandId, String code);

    boolean existsByBrandId(Long brandId);
    boolean existsByMaterialId(Long materialId);
    boolean existsByShapeId(Long shapeId);
    boolean existsByGenderId(Long genderId);

    /** Число активных моделей бренда — для карточки бренда в списке. */
    long countByBrand_IdAndArchivedFalse(Long brandId);
}
