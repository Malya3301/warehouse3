package com.example.warehouse.web.dto;

import com.example.warehouse.catalog.Variant;
import com.example.warehouse.service.VariantService;

/**
 * Результат создания варианта для окна «+ Новый вариант»: всё, что нужно показать
 * без перезагрузки страницы — штрихкод картинкой, подпись и ссылки.
 */
public record QuickVariantDto(Long id,
                              String barcode,
                              String title,
                              String subtitle,
                              String sizeLabel,
                              String outcome,
                              String barcodeUrl,
                              String variantUrl,
                              String printUrl) {

    public static QuickVariantDto of(Variant variant, VariantService.Outcome outcome) {
        var model = variant.getFrameModel();
        String brand = model.getBrand().getName();
        String sizeLabel = variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple();
        return new QuickVariantDto(
                variant.getId(),
                variant.getBarcode(),
                brand + " " + model.getCode(),
                variant.getColor().getName() + " · " + sizeLabel,
                sizeLabel,
                outcome.name(),
                "/barcode/" + variant.getBarcode() + ".png",
                "/variants/" + variant.getId(),
                "/variants/" + variant.getId() + "/print");
    }
}
