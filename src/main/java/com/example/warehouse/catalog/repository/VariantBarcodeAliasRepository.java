package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.Variant;
import com.example.warehouse.catalog.VariantBarcodeAlias;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface VariantBarcodeAliasRepository extends JpaRepository<VariantBarcodeAlias, Long> {
    Optional<VariantBarcodeAlias> findByBarcode(String barcode);
    Optional<VariantBarcodeAlias> findByVariantAndBarcode(Variant variant, String barcode);
    boolean existsByBarcode(String barcode);
    long countByVariantId(Long variantId);
}
