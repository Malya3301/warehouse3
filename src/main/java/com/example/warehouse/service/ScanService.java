package com.example.warehouse.service;

import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Stock;
import com.example.warehouse.catalog.Variant;
import com.example.warehouse.catalog.repository.LocationRepository;
import com.example.warehouse.catalog.repository.StockRepository;
import com.example.warehouse.catalog.repository.VariantRepository;
import com.example.warehouse.web.dto.ScanResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Поиск по отсканированному коду (шаг 6).
 *
 * Тип определяется по префиксу штрихкода (см. AGENTS.md):
 *   1xxxxxxx — вариант (оправа), 2xxxxxxx — ячейка. Префикс 3 зарезервирован под чемоданы,
 *   но штрихкодов и обработки для чемоданов нет (шаг 8), поэтому такой код — «неизвестный».
 * Неизвестный префикс и ненайденный код — это не ошибка сервера, а понятный ответ found=false.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ScanService {

    /** Штрихкоды хранятся строками; в камеру/сканер может попасть код с пробелами. */
    private static final int MAX_CODE_LENGTH = 20;

    private final VariantRepository variantRepository;
    private final LocationRepository locationRepository;
    private final StockRepository stockRepository;

    @Transactional(readOnly = true)
    public ScanResult scan(String rawCode) {
        String code = normalize(rawCode);
        if (code == null) {
            return ScanResult.notFound("Код не найден. Отсканируйте этикетку ещё раз или введите номер вручную.");
        }

        char prefix = code.charAt(0);
        if (prefix == '1' || prefix == '4') {   // 1 = оправа, 4 = аксессуар
            return byVariant(code);
        }
        if (prefix == '2') {
            return byLocation(code);
        }
        if (prefix == '3') {
            return ScanResult.notFound("Неизвестный код",
                    "Отсканируйте этикетку ячейки (начинается с 2), оправы (с 1) или аксессуара (с 4).");
        }
        return ScanResult.notFound("Код не найден",
                "Код должен начинаться с 1 (оправа), 2 (ячейка) или 4 (аксессуар).");
    }

    private ScanResult byVariant(String code) {
        Variant variant = variantRepository.findByBarcode(code).orElse(null);
        if (variant == null) {
            return ScanResult.notFound("Вариант с кодом " + code + " не найден.");
        }

        String title;
        String subtitle;
        String typeName = variant.isAccessory() ? "Аксессуар" : "Оправа";

        if (variant.isAccessory()) {
            String brandName = variant.getBrand() != null ? variant.getBrand().getName() : "—";
            String accTypeName = variant.getAccessoryType() != null ? variant.getAccessoryType().getName() : "Аксессуар";
            title = brandName + " · " + accTypeName;
            subtitle = variant.getColorsLabel();
        } else {
            FrameModel model = variant.getFrameModel();
            title = model.getBrand().getName() + " " + model.getCode();
            subtitle = variant.getColorsLabel() + " · " + sizeLabel(variant);
        }

        List<ScanResult.ScanCellRef> cells = new ArrayList<>();
        int totalQty = 0;
        int suitcaseQty = 0;

        for (Stock stock : stockRepository.findByVariantId(variant.getId())) {
            if (stock.getQty() <= 0) continue;
            Location location = stock.getLocation();
            String locationType = location.getType() == null ? "" : location.getType();
            String warehouseName = location.getWarehouse() != null ? location.getWarehouse().getName() : "";
            cells.add(new ScanResult.ScanCellRef(
                    location.getId(), location.getCode(), warehouseName, locationType,
                    stock.getQty(), "/variants/" + variant.getId()));

            if ("SUITCASE".equals(locationType) || "SHOWCASE".equals(locationType)) {
                suitcaseQty += stock.getQty();
            } else {
                totalQty += stock.getQty();
            }
        }

        cells.sort(Comparator.comparing(ScanResult.ScanCellRef::suitcase)
                .thenComparing(ScanResult.ScanCellRef::code, Comparator.nullsLast(String::compareTo)));

        return new ScanResult(true, "VARIANT", typeName + " найден(а)", code, title, subtitle,
                "/variants/" + variant.getId(), totalQty, suitcaseQty, cells, List.of());
    }

    private ScanResult byLocation(String code) {
        Location location = locationRepository.findByBarcode(code).orElse(null);
        if (location == null) {
            return ScanResult.notFound("Ячейка с кодом " + code + " не найдена.");
        }

        List<ScanResult.ScanItemRef> items = new ArrayList<>();
        for (Stock stock : stockRepository.findPositiveByLocationId(location.getId())) {
            Variant variant = stock.getVariant();
            Long modelId;
            String modelCode;
            String title;

            if (variant.isAccessory()) {
                modelId = null;
                String brandName = variant.getBrand() != null ? variant.getBrand().getName() : "—";
                String typeName = variant.getAccessoryType() != null ? variant.getAccessoryType().getName() : "Аксессуар";
                modelCode = typeName;
                title = brandName + " · " + typeName + " · " + variant.getColorsLabel();
            } else {
                FrameModel model = variant.getFrameModel();
                modelId = model.getId();
                modelCode = model.getCode();
                title = model.getBrand().getName() + " " + model.getCode() + " · " + variant.getColorsLabel();
            }

            items.add(new ScanResult.ScanItemRef(
                    variant.getId(), modelId, modelCode, variant.getBarcode(),
                    title, sizeLabel(variant), stock.getQty(), "/variants/" + variant.getId()));
        }
        items.sort(Comparator.comparing(ScanResult.ScanItemRef::title, Comparator.nullsLast(String::compareTo)));

        String type = location.getType() == null ? "" : location.getType();
        String typeLabel = "SUITCASE".equals(type) ? "Чемодан" : ("SHOWCASE".equals(type) ? "Витрина" : "Ячейка");
        String warehouseName = location.getWarehouse() != null ? location.getWarehouse().getName() : "";
        int totalQty = items.stream().mapToInt(ScanResult.ScanItemRef::qty).sum();

        String subtitle = warehouseName;
        if (items.size() == 1) {
            subtitle = subtitle + " · " + items.get(0).title();
        } else if (items.isEmpty()) {
            subtitle = subtitle + " · пусто";
        } else {
            subtitle = subtitle + " · позиций: " + items.size();
        }

        return new ScanResult(true, "CELL", typeLabel + " найдена", code,
                location.getCode(), subtitle, "/locations/" + location.getId(),
                totalQty, 0, List.of(), items);
    }

    public static String sizeLabel(Variant variant) {
        return variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple();
    }

    /** Приводит ввод к сохраняемому виду: обрезает пробелы и служебные символы сканера. */
    private String normalize(String rawCode) {
        if (rawCode == null) {
            return null;
        }
        String code = rawCode.trim().replaceAll("[\\p{Cntrl}]", "");
        if (code.isEmpty() || code.length() > MAX_CODE_LENGTH) {
            return null;
        }
        return code;
    }
}
