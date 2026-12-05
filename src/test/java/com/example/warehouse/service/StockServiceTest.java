package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class StockServiceTest {

    @Autowired
    private StockService stockService;

    @Autowired
    private StockRepository stockRepository;

    @Autowired
    private MovementRepository movementRepository;

    @Autowired
    private OperationRepository operationRepository;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private LocationRepository locationRepository;

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private FrameModelRepository frameModelRepository;

    @Autowired
    private VariantRepository variantRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private StockMovementReport stockMovementReport;

    @Autowired
    private EntityManager entityManager;

    private AppUser testUser;
    private Warehouse testWarehouse;
    private Location cell1;
    private Location cell2;
    private Variant variantModelA;
    private Variant variantModelA2;
    private Variant variantModelB;

    @Test
    void priceChangesDoNotRewriteMovementsReversalsOrReports() throws IOException {
        Long modelId = variantModelA.getFrameModel().getId();
        Operation withoutCost = stockService.receiveStock(variantModelA, cell1, 1, testUser, "Без цены");
        frameModelRepository.findById(modelId).orElseThrow().setCost(new BigDecimal("1250.50"));
        Operation receipt = stockService.receiveStock(variantModelA, cell1, 4, testUser, "По первой цене");
        frameModelRepository.findById(modelId).orElseThrow().setCost(new BigDecimal("1500.00"));
        Operation shipment = stockService.shipStock(List.of(new StockService.ShipmentLine(variantModelA, cell1, 2)),
                testUser, null, null);
        frameModelRepository.findById(modelId).orElseThrow().setCost(new BigDecimal("2000.00"));
        Operation reversal = stockService.reverseOperation(shipment.getId(), testUser, null);
        entityManager.flush();
        entityManager.clear();

        assertEquals(new BigDecimal("2000.00"), frameModelRepository.findById(modelId).orElseThrow().getCost());
        assertNull(movementRepository.findByOperationId(withoutCost.getId()).get(0).getUnitCost());
        assertEquals(new BigDecimal("1250.50"), movementRepository.findByOperationId(receipt.getId()).get(0).getUnitCost());
        assertEquals(new BigDecimal("1500.00"), movementRepository.findByOperationId(shipment.getId()).get(0).getUnitCost());
        assertEquals(new BigDecimal("1500.00"), movementRepository.findByOperationId(reversal.getId()).get(0).getUnitCost());

        LocalDate day = LocalDate.now(ZoneId.of("Europe/Moscow"));
        var period = new StockMovementReport.Period(day, day);
        String csv = new String(stockMovementReport.createCsv(period), StandardCharsets.UTF_8);
        assertTrue(csv.contains(";" + receipt.getId() + ";\"Приёмка\";"));
        assertTrue(csv.lines().anyMatch(row -> row.startsWith("\"Расход\";")
                && row.contains(";" + shipment.getId() + ";\"Отгрузка\";") && row.contains(";2;1500.00;3000.00;")));
        assertTrue(csv.lines().anyMatch(row -> row.startsWith("\"Итоги\";")
                && row.endsWith(";0;7;2;5;2000.00;10000.00;;3000.00")));

        byte[] report = stockMovementReport.create(period);
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(report))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().equals("xl/worksheets/sheet2.xml")) {
                    String xml = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                    assertTrue(xml.contains("<c r=\"M3\"><v>1500.00</v></c>"));
                    assertTrue(xml.contains("<c r=\"N3\"><v>3000.00</v></c>"));
                    return;
                }
            }
        }
        fail("В файле отсутствует лист «Расход»");
    }

    @BeforeEach
    void setUp() {
        testUser = appUserRepository.findByUsername("admin").orElseGet(() -> {
            AppUser u = new AppUser();
            u.setUsername("test_admin_" + UUID.randomUUID());
            u.setPassword("hash");
            u.setRole("ADMIN");
            return appUserRepository.save(u);
        });

        testWarehouse = new Warehouse();
        testWarehouse.setName("Test Warehouse " + UUID.randomUUID());
        testWarehouse.setType("WAREHOUSE");
        testWarehouse = warehouseRepository.save(testWarehouse);

        cell1 = new Location();
        cell1.setWarehouse(testWarehouse);
        cell1.setCode("T-1-1-" + UUID.randomUUID().toString().substring(0, 5));
        cell1.setRackCode("T");
        cell1.setShelfNumber(1);
        cell1.setCellNumber(1);
        cell1.setType("SHELF");
        cell1.setBarcode(String.valueOf(System.currentTimeMillis() + 1));
        cell1 = locationRepository.save(cell1);

        cell2 = new Location();
        cell2.setWarehouse(testWarehouse);
        cell2.setCode("T-1-2-" + UUID.randomUUID().toString().substring(0, 5));
        cell2.setRackCode("T");
        cell2.setShelfNumber(1);
        cell2.setCellNumber(2);
        cell2.setType("SHELF");
        cell2.setBarcode(String.valueOf(System.currentTimeMillis() + 2));
        cell2 = locationRepository.save(cell2);

        Brand brand = new Brand();
        brand.setName("Brand " + UUID.randomUUID());
        brand = brandRepository.save(brand);

        Color color1 = new Color();
        color1.setCode("TC1-" + UUID.randomUUID().toString().substring(0, 5));
        color1.setName("Test Color 1");
        color1 = colorRepository.save(color1);

        Color color2 = new Color();
        color2.setCode("TC2-" + UUID.randomUUID().toString().substring(0, 5));
        color2.setName("Test Color 2");
        color2 = colorRepository.save(color2);

        FrameModel modelA = new FrameModel();
        modelA.setBrand(brand);
        modelA.setCode("MA-" + UUID.randomUUID().toString().substring(0, 5));
        modelA = frameModelRepository.save(modelA);

        FrameModel modelB = new FrameModel();
        modelB.setBrand(brand);
        modelB.setCode("MB-" + UUID.randomUUID().toString().substring(0, 5));
        modelB = frameModelRepository.save(modelB);

        variantModelA = new Variant();
        variantModelA.setFrameModel(modelA);
        variantModelA.setColor(color1);
        variantModelA.setSizeLens(50);
        variantModelA.setSizeBridge(18);
        variantModelA.setSizeTemple(140);
        variantModelA.setBarcode("10" + System.currentTimeMillis() % 1000000);
        variantModelA = variantRepository.save(variantModelA);

        variantModelA2 = new Variant();
        variantModelA2.setFrameModel(modelA);
        variantModelA2.setColor(color2);
        variantModelA2.setSizeLens(52);
        variantModelA2.setSizeBridge(18);
        variantModelA2.setSizeTemple(140);
        variantModelA2.setBarcode("11" + (System.currentTimeMillis() + 1) % 1000000);
        variantModelA2 = variantRepository.save(variantModelA2);

        variantModelB = new Variant();
        variantModelB.setFrameModel(modelB);
        variantModelB.setColor(color1);
        variantModelB.setSizeLens(55);
        variantModelB.setSizeBridge(18);
        variantModelB.setSizeTemple(145);
        variantModelB.setBarcode("12" + (System.currentTimeMillis() + 2) % 1000000);
        variantModelB = variantRepository.save(variantModelB);
    }

    @Test
    void testReceiveStockSuccess() {
        stockService.receiveStock(variantModelA, cell1, 10, testUser, "Первичный приход");

        Stock stock = stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).orElseThrow();
        assertEquals(10, stock.getQty());

        List<Movement> movements = movementRepository.findByLocationIdOrderByOperationCreatedAtDesc(cell1.getId());
        assertEquals(1, movements.size());
        assertEquals(10, movements.get(0).getDelta());
    }

    @Test
    void testDisallowSecondModelInSameCell() {
        stockService.receiveStock(variantModelA, cell1, 5, testUser, "Приём модели А");

        // Попытка принять модель B в ту же ячейку должна выбросить IllegalStateException
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            stockService.receiveStock(variantModelB, cell1, 3, testUser, "Приём модели B");
        });
        assertTrue(ex.getMessage().contains("уже находится другая модель"));

        // В то же время второй вариант ТОЙ ЖЕ модели А должен успешно приниматься в ячейку
        assertDoesNotThrow(() -> {
            stockService.receiveStock(variantModelA2, cell1, 4, testUser, "Приём второго варианта модели А");
        });

        Stock stockA1 = stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).orElseThrow();
        Stock stockA2 = stockRepository.findByVariantIdAndLocationId(variantModelA2.getId(), cell1.getId()).orElseThrow();
        assertEquals(5, stockA1.getQty());
        assertEquals(4, stockA2.getQty());
    }

    @Test
    void testNegativeStockRejection() {
        stockService.receiveStock(variantModelA, cell1, 5, testUser, "Приём");

        // Списание больше чем есть должно выбросить исключение и не создать отрицательный остаток
        assertThrows(IllegalStateException.class, () -> {
            stockService.adjustStock(variantModelA, cell1, -10, "Корректировка недостачи", testUser, "Ошибка");
        });

        Stock stock = stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).orElseThrow();
        assertEquals(5, stock.getQty());
    }

    @Test
    void testReverseOperation() {
        Operation receiptOp = stockService.receiveStock(variantModelA, cell1, 8, testUser, "Приём для отмены");
        assertEquals(8, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());

        Operation reverseOp = stockService.reverseOperation(receiptOp.getId(), testUser, "Отмена приёма");
        assertNotNull(reverseOp);
        assertEquals("REVERSE", reverseOp.getType());
        assertEquals(receiptOp.getId(), reverseOp.getReverses().getId());

        Stock stockAfterReverse = stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).orElseThrow();
        assertEquals(0, stockAfterReverse.getQty());

        // Повторная отмена должна быть запрещена
        assertThrows(IllegalStateException.class, () -> {
            stockService.reverseOperation(receiptOp.getId(), testUser, "Повторная отмена");
        });
    }

    @Test
    void testClearCellCreatesOperationAndZeroesStock() {
        stockService.receiveStock(variantModelA, cell1, 7, testUser, "Приём");
        stockService.receiveStock(variantModelA2, cell1, 3, testUser, "Приём 2");

        Operation clearOp = stockService.clearCell(cell1, testUser, "Полная очистка ячейки");
        assertEquals("CLEAR_CELL", clearOp.getType());

        assertEquals(0, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(0, stockRepository.findByVariantIdAndLocationId(variantModelA2.getId(), cell1.getId()).get().getQty());

        List<Movement> cellMovements = movementRepository.findByOperationId(clearOp.getId());
        assertEquals(2, cellMovements.size());
    }
    // ==================== ШАГ 7: ВЫГРУЗКА (SHIPMENT) ====================

    @Test
    void shipmentReplayKeepsOriginalOperationAndStock() {
        stockService.receiveStock(variantModelA, cell1, 5, testUser, null);
        var lines = List.of(new StockService.ShipmentLine(variantModelA, cell1, 3));
        UUID requestKey = UUID.randomUUID();
        Operation first = stockService.shipStock(lines, testUser, null, null, null, requestKey);
        Operation replay = stockService.shipStock(lines, testUser, null, null, null, requestKey);
        assertEquals(first.getId(), replay.getId());
        assertEquals(2, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).orElseThrow().getQty());
        assertEquals(1, movementRepository.findByOperationId(first.getId()).size());
    }

    @Test
    void quickSampleMoveRejectsDuplicateAndReturnsOnePiece() {
        cell2.setType("SHOWCASE");
        locationRepository.saveAndFlush(cell2);
        stockService.receiveStock(variantModelA, cell1, 3, testUser, null);
        stockService.moveSample(cell1.getId(), cell2.getId(), variantModelA.getId(), testUser);
        assertThrows(IllegalArgumentException.class, () ->
                stockService.moveSample(cell1.getId(), cell2.getId(), variantModelA.getId(), testUser));
        stockService.moveSample(cell2.getId(), cell1.getId(), variantModelA.getId(), testUser);
        assertEquals(3, stockRepository.sumQtyByLocationId(cell1.getId()));
        assertEquals(0, stockRepository.sumQtyByLocationId(cell2.getId()));
    }

    @Test
    void transfersPreserveTotalsAndAllowReturnFromShowcase() {
        Warehouse showcase = new Warehouse();
        showcase.setName("Test Showcase " + UUID.randomUUID());
        showcase.setType("SHOWCASE");
        cell2.setWarehouse(warehouseRepository.save(showcase));
        cell2 = locationRepository.saveAndFlush(cell2);
        stockService.receiveStock(variantModelA, cell1, 6, testUser, null);
        stockService.transferVariant(variantModelA, cell1, cell2, 2, testUser, null);
        assertEquals(2, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell2.getId()).orElseThrow().getQty());
        assertThrows(IllegalStateException.class, () -> stockService.shipStock(
                List.of(new StockService.ShipmentLine(variantModelA, cell2, 1)), testUser, null, null));
        stockService.transferVariant(variantModelA, cell2, cell1, 2, testUser, null);
        assertEquals(6, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).orElseThrow().getQty());
        assertTrue(stockService.checkDiscrepancies().isEmpty());
    }

    @Test
    void testShipmentSuccess() {
        stockService.receiveStock(variantModelA, cell1, 10, testUser, "Приём");
        stockService.receiveStock(variantModelB, cell2, 6, testUser, "Приём");

        Operation shipment = stockService.shipStock(List.of(
                new StockService.ShipmentLine(variantModelA, cell1, 4),
                new StockService.ShipmentLine(variantModelB, cell2, 2)),
                testUser, "Магазин «Оптика»", "Отгрузка по счёту");

        assertEquals("SHIPMENT", shipment.getType());
        assertEquals("Магазин «Оптика»", shipment.getRecipient());
        assertEquals(6, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(4, stockRepository.findByVariantIdAndLocationId(variantModelB.getId(), cell2.getId()).get().getQty());

        List<Movement> movements = movementRepository.findByOperationId(shipment.getId());
        assertEquals(2, movements.size());
        assertTrue(movements.stream().allMatch(m -> m.getDelta() < 0));
    }

    @Test
    void testShipmentRejectedWhenQtyExceedsStock() {
        stockService.receiveStock(variantModelA, cell1, 3, testUser, "Приём");

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                stockService.shipStock(List.of(new StockService.ShipmentLine(variantModelA, cell1, 5)),
                        testUser, null, null));
        assertTrue(ex.getMessage().contains("Недостаточно остатка"));

        // Остаток не изменился
        assertEquals(3, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
    }

    @Test
    void testShipmentAllOrNothingOnBadLine() {
        stockService.receiveStock(variantModelA, cell1, 10, testUser, "Приём");
        stockService.receiveStock(variantModelB, cell2, 2, testUser, "Приём");

        long shipmentsBefore = operationRepository.findAll().stream()
                .filter(o -> "SHIPMENT".equals(o.getType())).count();

        // Вторая строка превышает остаток — вся операция должна отклониться, первая строка не списывается
        assertThrows(IllegalStateException.class, () ->
                stockService.shipStock(List.of(
                        new StockService.ShipmentLine(variantModelA, cell1, 5),
                        new StockService.ShipmentLine(variantModelB, cell2, 99)),
                        testUser, null, null));

        assertEquals(10, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(2, stockRepository.findByVariantIdAndLocationId(variantModelB.getId(), cell2.getId()).get().getQty());

        long shipmentsAfter = operationRepository.findAll().stream()
                .filter(o -> "SHIPMENT".equals(o.getType())).count();
        assertEquals(shipmentsBefore, shipmentsAfter); // операция не создана
    }

    @Test
    void testCancelShipmentRestoresStock() {
        stockService.receiveStock(variantModelA, cell1, 10, testUser, "Приём");
        Operation shipment = stockService.shipStock(List.of(
                new StockService.ShipmentLine(variantModelA, cell1, 7)),
                testUser, "Магазин", null);
        assertEquals(3, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());

        Operation reversal = stockService.reverseOperation(shipment.getId(), testUser, "Отмена выгрузки");
        assertEquals("REVERSE", reversal.getType());
        assertEquals(shipment.getId(), reversal.getReverses().getId());
        assertEquals(10, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());

        // Повторная отмена запрещена
        assertThrows(IllegalStateException.class, () ->
                stockService.reverseOperation(shipment.getId(), testUser, "Ещё раз"));
    }

    @Test
    void testShipmentEmptyLinesRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                stockService.shipStock(List.of(), testUser, null, null));
        assertThrows(IllegalArgumentException.class, () ->
                stockService.shipStock(List.of(new StockService.ShipmentLine(variantModelA, cell1, 0)),
                        testUser, null, null));
    }

    // ============ ВЫГРУЗКА ОДНОГО ВАРИАНТА ИЗ НЕСКОЛЬКИХ ЯЧЕЕК ============

    @Test
    void testShipmentSameVariantFromTwoCells() {
        stockService.receiveStock(variantModelA, cell1, 4, testUser, "Приём");
        stockService.receiveStock(variantModelA, cell2, 3, testUser, "Приём");

        // Одна выгрузка: две строки одного варианта из разных ячеек
        Operation shipment = stockService.shipStock(List.of(
                new StockService.ShipmentLine(variantModelA, cell1, 4),
                new StockService.ShipmentLine(variantModelA, cell2, 2)),
                testUser, "Магазин", "Отгрузка из двух ячеек");

        assertEquals("SHIPMENT", shipment.getType());
        assertEquals(0, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(1, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell2.getId()).get().getQty());

        List<Movement> movements = movementRepository.findByOperationId(shipment.getId());
        assertEquals(2, movements.size());
        assertTrue(movements.stream().allMatch(m -> m.getDelta() < 0));
    }

    @Test
    void testShipmentDuplicatePairsAreMergedAndCheckedTogether() {
        stockService.receiveStock(variantModelA, cell1, 5, testUser, "Приём");

        // Дубли пары «вариант + ячейка» суммируются: 3 + 3 = 6 > 5 — отклоняется целиком
        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                stockService.shipStock(List.of(
                        new StockService.ShipmentLine(variantModelA, cell1, 3),
                        new StockService.ShipmentLine(variantModelA, cell1, 3)),
                        testUser, null, null));
        assertTrue(ex.getMessage().contains("Недостаточно остатка"));
        assertEquals(5, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());

        // Сумма в пределах остатка: 3 + 2 = 5 — проходит одним движением на пару
        Operation shipment = stockService.shipStock(List.of(
                new StockService.ShipmentLine(variantModelA, cell1, 3),
                new StockService.ShipmentLine(variantModelA, cell1, 2)),
                testUser, null, null);
        assertEquals(0, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(1, movementRepository.findByOperationId(shipment.getId()).size());
        assertEquals(-5, movementRepository.findByOperationId(shipment.getId()).get(0).getDelta());
    }

    @Test
    void testShipmentTwoCellsOverageInOneRollsBackEverything() {
        stockService.receiveStock(variantModelA, cell1, 10, testUser, "Приём");
        stockService.receiveStock(variantModelA, cell2, 2, testUser, "Приём");

        // Вторая ячейка не вытягивает 3 шт. — откатывается вся выгрузка, включая первую строку
        assertThrows(IllegalStateException.class, () ->
                stockService.shipStock(List.of(
                        new StockService.ShipmentLine(variantModelA, cell1, 5),
                        new StockService.ShipmentLine(variantModelA, cell2, 3)),
                        testUser, null, null));

        assertEquals(10, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(2, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell2.getId()).get().getQty());
    }

    @Test
    void testShipmentLastUnitTwiceNoNegativeStock() {
        stockService.receiveStock(variantModelA, cell1, 1, testUser, "Приём");

        // Первый запрос забирает последнюю штуку, второй такой же — отклоняется, остаток не уходит в минус
        stockService.shipStock(List.of(new StockService.ShipmentLine(variantModelA, cell1, 1)), testUser, null, null);
        assertThrows(IllegalStateException.class, () ->
                stockService.shipStock(List.of(new StockService.ShipmentLine(variantModelA, cell1, 1)),
                        testUser, null, null));

        Stock stock = stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).orElseThrow();
        assertEquals(0, stock.getQty());
        assertTrue(stock.getQty() >= 0);
    }

    @Test
    void legacyInventoryOperationIsVisibleAndReconciliationStaysConsistent() {
        stockService.receiveStock(variantModelA, cell1, 5, testUser, "Приём");

        Operation legacy = new Operation();
        legacy.setType("INVENTORY");
        legacy.setCreatedAt(Instant.now());
        legacy.setUser(testUser);
        legacy.setLocationTo(cell1);
        legacy.setComment("Инвентаризация (устаревшая операция)");
        legacy = operationRepository.saveAndFlush(legacy);

        Movement movement = new Movement();
        movement.setOperation(legacy);
        movement.setVariant(variantModelA);
        movement.setLocation(cell1);
        movement.setDelta(-1);
        movementRepository.saveAndFlush(movement);
        int updated = stockRepository.updateQtyAtomically(variantModelA.getId(), cell1.getId(), -1);
        assertEquals(1, updated);

        assertEquals("INVENTORY", operationRepository.findById(legacy.getId()).orElseThrow().getType());
        assertTrue(movementRepository.findByOperationId(legacy.getId()).stream()
                .anyMatch(m -> m.getDelta() == -1));
        assertTrue(stockService.checkDiscrepancies().isEmpty(),
                "Старая операция INVENTORY должна по-прежнему участвовать в сверке остатков");
    }

    @Test
    void testCancelShipmentFromTwoCellsRestoresBoth() {
        stockService.receiveStock(variantModelA, cell1, 5, testUser, "Приём");
        stockService.receiveStock(variantModelA, cell2, 5, testUser, "Приём");

        Operation shipment = stockService.shipStock(List.of(
                new StockService.ShipmentLine(variantModelA, cell1, 3),
                new StockService.ShipmentLine(variantModelA, cell2, 2)),
                testUser, "Магазин", null);
        assertEquals(2, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(3, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell2.getId()).get().getQty());

        Operation reversal = stockService.reverseOperation(shipment.getId(), testUser, "Отмена");
        assertEquals("REVERSE", reversal.getType());
        assertEquals(5, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell1.getId()).get().getQty());
        assertEquals(5, stockRepository.findByVariantIdAndLocationId(variantModelA.getId(), cell2.getId()).get().getQty());
    }
}
