package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.FrameModel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface FrameModelRepository extends JpaRepository<FrameModel, Long> {
    Optional<FrameModel> findByCode(String code);
    List<FrameModel> findByBrand_IdAndArchivedFalseOrderByCodeDesc(Long brandId);

    @Query(value = "SELECT nextval('seq_model_code')", nativeQuery = true)
    Long getNextModelCodeSeq();

    List<FrameModel> findByBrandIdAndArchivedFalseOrderByCode(Long brandId);

    Optional<FrameModel> findByBrandIdAndCode(Long brandId, String code);
}