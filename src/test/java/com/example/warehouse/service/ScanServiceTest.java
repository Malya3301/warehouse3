package com.example.warehouse.service;

import com.example.warehouse.catalog.Brand;
import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Variant;
import com.example.warehouse.catalog.Warehouse;
import com.example.warehouse.catalog.repository.BrandRepository;
import com.example.warehouse.catalog.repository.ColorRepository;
import com.example.warehouse.catalog.repository.FrameModelRepository;
import com.example.warehouse.catalog.repository.LocationRepository;
import com.example.warehouse.catalog.repository.VariantRepository;
import com.example.warehouse.catalog.repository.WarehouseRepository;
import com.example.warehouse.web.dto.ScanResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Шаг 6: поиск по коду должен различать оправу (префикс 1), ячейку (префикс 2)
 * и возвращать понятный «не найден» вместо ошибки.
 */
@SpringBootTest
@Transactional
class ScanServiceTest {

    @Autowired
    private ScanService scanService;
    @Autowired
    private VariantRepository variantRepository;
    @Autowired
    private LocationRepository locationRepository;
    @Autowired
    private WarehouseRepository warehouseRepository;
    @Autowired
    private BrandRepository brandRepository;
    @Autowired
    private ColorRepository colorRepository;
    @Autowired
    private FrameModelRepository frameModelRepository;
    @Autowired
    private StockService stockService;
    @Autowired
    private com.example.warehouse.catalog.repository.AppUserRepository appUserRepository;

    private Variant variant;
    private Location cell;

    @BeforeEach
    void setUp() {
        var user = appUserRepository.findByUsername("admin").orElseThrow();

        Warehouse warehouse = new Warehouse();
        warehouse.setName("Скан-склад " + UUID.randomUUID());
        warehouse.setType("WAREHOUSE");
        warehouse = warehouseRepository.save(warehouse);

        cell = new Location();
        cell.setWarehouse(warehouse);
        cell.setRackCode("S");
        cell.setShelfNumber(1);
        cell.setCellNumber(1);
        cell.setCode("S-1-1-" + UUID.randomUUID().toString().substring(0, 5));
        cell.setType("SHELF");
        cell.setBarcode("2" + (System.nanoTime() % 10000000));
        cell = locationRepository.save(cell);

        Brand brand = new Brand();
        brand.setName("Скан-бренд " + UUID.randomUUID());
        brand = brandRepository.save(brand);

        Color color = new Color();
        color.setCode("SC-" + UUID.randomUUID().toString().substring(0, 5));
        color.setName("Скан-цвет");
        color = colorRepository.save(color);

        FrameModel model = new FrameModel();
        model.setBrand(brand);
        model.setCode("SM-" + UUID.randomUUID().toString().substring(0, 5));
        model = frameModelRepository.save(model);

        variant = new Variant();
        variant.setFrameModel(model);
        variant.setColor(color);
        variant.setSizeLens(50);
        variant.setSizeBridge(18);
        variant.setSizeTemple(140);
        variant.setBarcode("1" + (System.nanoTime() % 10000000));
        variant = variantRepository.save(variant);

        stockService.receiveStock(variant, cell, 12, user, "Тест сканера").operation();
    }

    @Test
    void findsVariantByBarcodeWithCells() {
        ScanResult result = scanService.scan(variant.getBarcode());

        assertTrue(result.found());
        assertEquals("VARIANT", result.type());
        assertEquals(12, result.totalQty());
        assertEquals(1, result.cells().size());
        assertEquals(cell.getCode(), result.cells().get(0).code());
        assertEquals(12, result.cells().get(0).qty());
    }

    @Test
    void findsCellByBarcodeWithContent() {
        ScanResult result = scanService.scan(cell.getBarcode());

        assertTrue(result.found());
        assertEquals("CELL", result.type());
        assertEquals(cell.getCode(), result.title());
        assertEquals(12, result.totalQty());
        assertEquals(1, result.items().size());
        assertEquals(variant.getBarcode(), result.items().get(0).barcode());
    }

    @Test
    void unknownCodeIsNotFoundNotAnError() {
        assertFalse(scanService.scan("ABC").found());
        assertFalse(scanService.scan("").found());
        assertFalse(scanService.scan(null).found());
        // Префикс ячейки, но такого кода в базе нет
        assertFalse(scanService.scan("2999999").found());
    }
}
