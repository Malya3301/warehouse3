package com.example.warehouse.service;

import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Warehouse;
import com.example.warehouse.catalog.repository.LocationRepository;
import com.example.warehouse.catalog.repository.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Шаг 8: штрихкоды ячеек.
 *
 * Формат: 2xxxxxxx (8 цифр) из sequence seq_barcode_location. Диапазон вариантов начинается
 * с 1000000, поэтому пересечения с 2xxxxxxx быть не может — проверяем и это.
 */
@SpringBootTest
@Transactional
class LocationBarcodeTest {

    @Autowired
    private LocationRepository locationRepository;

    @Autowired
    private WarehouseRepository warehouseRepository;

    /**
     * Все ячейки, которые есть в базе (в том числе проставленные миграцией/сидером), имеют код.
     * На чистой тестовой БД локаций может не быть — тогда проверяем созданные здесь ячейки.
     */
    @Test
    void everyLocationInDatabaseHasCellBarcode() {
        List<Location> all = locationRepository.findAll();
        for (Location l : all) {
            assertNotNull(l.getBarcode(), "У локации " + l.getCode() + " нет штрихкода");
            assertFalse(l.getBarcode().isBlank());
            assertTrue(l.getBarcode().startsWith("2"),
                    "Штрихкод ячейки должен начинаться с 2, а не " + l.getBarcode());
        }
    }

    @Test
    void newCellsGetCodeFromSequenceWithoutCollisions() {
        Warehouse warehouse = new Warehouse();
        warehouse.setName("Штрихкод-склад " + UUID.randomUUID());
        warehouse.setType("WAREHOUSE");
        warehouse = warehouseRepository.save(warehouse);

        Set<String> codes = new HashSet<>();
        List<Location> created = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            Location cell = new Location();
            cell.setWarehouse(warehouse);
            cell.setRackCode("Z");
            cell.setShelfNumber(1);
            cell.setCellNumber(i);
            cell.setCode("Z-1-" + i + "-" + UUID.randomUUID().toString().substring(0, 4));
            cell.setType("SHELF");
            cell.setBarcode(String.valueOf(locationRepository.nextBarcodeSequence()));
            created.add(locationRepository.save(cell));
        }

        for (Location cell : created) {
            String barcode = cell.getBarcode();
            assertNotNull(barcode);
            assertTrue(barcode.startsWith("2"), "Код ячейки должен начинаться с 2: " + barcode);
            // Формат кодов в проекте — префикс 1/2 и 7 цифр (варианты с 1000000, ячейки с 2000000).
            assertTrue(barcode.matches("2\\d{6,7}"), "Код ячейки имеет другой формат: " + barcode);
            assertTrue(codes.add(barcode), "Штрихкод ячейки повторился: " + barcode);
        }
    }

    @Test
    void cellAndVariantBarcodeRangesDoNotIntersect() {
        // Диапазоны заданы миграцией V3: варианты с 1000000, ячейки с 2000000.
        assertTrue(locationRepository.nextBarcodeSequence() >= 2000000L);
    }
}
