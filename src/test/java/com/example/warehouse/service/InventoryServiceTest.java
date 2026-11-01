package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

@SpringBootTest
@Transactional
class InventoryServiceTest {
    @Autowired InventoryService inventoryService;
    @Autowired StockService stockService;
    @Autowired StockRepository stockRepository;
    @Autowired MovementRepository movementRepository;
    @Autowired OperationRepository operationRepository;
    @Autowired InventoryRepository inventoryRepository;
    @Autowired InventoryLineRepository lineRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired BrandRepository brandRepository;
    @Autowired ColorRepository colorRepository;
    @Autowired FrameModelRepository modelRepository;
    @Autowired VariantRepository variantRepository;
    @Autowired AppUserRepository userRepository;
    @Autowired InventoryReasonRepository reasonRepository;
    @Autowired InventoryCellRepository cellRepository;

    AppUser admin, warehouseUser, rep;
    Warehouse warehouse;
    Location a, b, showcase;
    Variant variant;

    @BeforeEach
    void setUp() {
        admin = user("inventory_admin", "ADMIN");
        warehouseUser = user("inventory_wh", "WAREHOUSE");
        rep = user("inventory_rep", "REPRESENTATIVE");
        warehouse = new Warehouse(); warehouse.setName("Inventory " + UUID.randomUUID()); warehouse.setType("WAREHOUSE");
        warehouse = warehouseRepository.save(warehouse);
        a = location("A1-1-1", "SHELF", "A1", 1, 1);
        b = location("A1-1-2", "SHELF", "A1", 1, 2);
        showcase = location("SHOW-1", "SHOWCASE", null, null, null);
        Brand brand = new Brand(); brand.setName("Inventory brand " + UUID.randomUUID()); brand = brandRepository.save(brand);
        Color color = new Color(); color.setName("Inventory color"); color.setCode("IC" + UUID.randomUUID().toString().substring(0, 6)); color = colorRepository.save(color);
        FrameModel model = new FrameModel(); model.setBrand(brand); model.setCode("I" + UUID.randomUUID().toString().substring(0, 6)); model = modelRepository.save(model);
        variant = new Variant(); variant.setFrameModel(model); variant.setColor(color); variant.setSizeLens(50); variant.setSizeBridge(18);
        variant.setSizeTemple(140); variant.setBarcode("1" + UUID.randomUUID().toString().replace("-", "").substring(0, 7));
        variant = variantRepository.save(variant);
    }

    @Test
    void snapshotsCellsAndExcludesShowcaseAndRejectsOverlappingArea() {
        stockService.receiveStock(variant, a, 5, admin, "opening").operation();
        stockService.receiveStock(variant, showcase, 9, admin, "showcase").operation();
        Inventory inv = inventoryService.create("WAREHOUSE", warehouse.getId(), null, null, true, null, warehouseUser.getUsername());
        assertEquals(2, inventoryService.cells(inv.getId()).size());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        InventoryLine line = inventoryService.lines(inv.getId()).stream().filter(l -> l.getLocation().getId().equals(a.getId())).findFirst().orElseThrow();
        assertEquals(5, line.getExpectedQty());
        assertThrows(IllegalStateException.class, () -> inventoryService.create("CELL", a.getId(), null, null, true, null, admin.getUsername()));
    }

    @Test
    void activeInventoryWarnsButAllowsMovementAndCancelStopsWarnings() {
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        StockService.OperationWithWarning result = stockService.receiveStock(variant, a, 1, admin, "during count");
        assertNotNull(result.operation());
        assertEquals(1, stockRepository.findByVariantIdAndLocationId(variant.getId(), a.getId()).orElseThrow().getQty());
        assertNotNull(result.warning());
        assertTrue(result.warning().contains("инвентаризации №" + inv.getNumber()));
        inventoryService.cancel(inv.getId(), warehouseUser.getUsername());
        StockService.OperationWithWarning afterCancel = stockService.receiveStock(variant, a, 1, admin, "after cancel");
        assertNull(afterCancel.warning());
    }

    @Test
    void scanUndoEmptyCellAndFinishRequireEveryCellMarked() {
        Inventory inv = inventoryService.create("WAREHOUSE", warehouse.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        assertThrows(IllegalStateException.class, () -> inventoryService.finishCounting(inv.getId()));
        inventoryService.scan(inv.getId(), a.getId(), variant.getBarcode(), warehouseUser.getUsername());
        assertEquals(1, inventoryService.lines(inv.getId()).get(0).getCountedQty());
        inventoryService.undoLast(inv.getId(), a.getId(), warehouseUser.getUsername());
        assertEquals(0, inventoryService.lines(inv.getId()).get(0).getCountedQty());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), b.getId(), true, warehouseUser.getUsername());
        inventoryService.finishCounting(inv.getId());
        assertEquals(InventoryService.REVIEW, inventoryService.get(inv.getId()).getStatus());
    }

    @Test
    void postingUsesMarkedExpectedQtyAndPersistsInventoryOperationAndReason() {
        stockService.receiveStock(variant, a, 8, admin, "opening").operation();
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        InventoryLine line = inventoryService.lines(inv.getId()).get(0);
        inventoryService.manual(inv.getId(), a.getId(), variant.getId(), 6, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        inventoryService.finishCounting(inv.getId());
        assertThrows(IllegalStateException.class, () -> inventoryService.post(inv.getId(), warehouseUser.getUsername(), false));
        InventoryReason reason = reasonRepository.findByActiveTrueOrderByName().get(0);
        inventoryService.setLineReason(inv.getId(), line.getId(), reason.getId(), "counted", admin.getUsername());
        inventoryService.post(inv.getId(), admin.getUsername(), false);
        assertEquals(6, stockRepository.findByVariantIdAndLocationId(variant.getId(), a.getId()).orElseThrow().getQty());
        Operation operation = operationRepository.findAll().stream().filter(o -> o.getInventory() != null && o.getInventory().getId().equals(inv.getId())).findFirst().orElseThrow();
        assertEquals("INVENTORY", operation.getType());
        assertEquals(inv.getId(), operation.getInventory().getId());
        assertThrows(IllegalStateException.class, () -> inventoryService.cancel(inv.getId(), admin.getUsername()));
    }

    @Test
    void shipmentAfterMarkedCellDoesNotDistortDifference() {
        stockService.receiveStock(variant, a, 10, admin, "opening").operation();
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        inventoryService.manual(inv.getId(), a.getId(), variant.getId(), 6, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        InventoryLine line = lineFor(inv, a, variant);
        assertEquals(10, line.getExpectedQty());
        assertEquals(-4, line.getDiff());
        stockService.shipStock(List.of(new StockService.ShipmentLine(variant, a, 3)), admin, "shipment after mark", null);
        line = lineFor(inv, a, variant);
        assertEquals(10, line.getExpectedQty());
        assertEquals(-4, line.getDiff());
    }

    @Test
    void receiptAfterMarkedCellIsNotPostedByInventory() {
        stockService.receiveStock(variant, a, 5, admin, "opening").operation();
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        inventoryService.manual(inv.getId(), a.getId(), variant.getId(), 5, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        stockService.receiveStock(variant, a, 2, admin, "receipt after mark").operation();
        inventoryService.finishCounting(inv.getId());
        InventoryLine line = lineFor(inv, a, variant);
        InventoryReason reason = reasonRepository.findByActiveTrueOrderByName().get(0);
        inventoryService.setLineReason(inv.getId(), line.getId(), reason.getId(), "test", admin.getUsername());
        inventoryService.post(inv.getId(), admin.getUsername(), false);
        // Новые 2 шт., принятые после отметки, инвентаризация не списывает.
        assertEquals(7, stockRepository.findByVariantIdAndLocationId(variant.getId(), a.getId()).orElseThrow().getQty());
    }

    @Test
    void movementBetweenFirstScanAndMarkRequiresRecountOrConfirmation() {
        stockService.receiveStock(variant, a, 5, admin, "opening").operation();
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        inventoryService.scan(inv.getId(), a.getId(), variant.getBarcode(), warehouseUser.getUsername());
        stockService.shipStock(List.of(new StockService.ShipmentLine(variant, a, 1)), admin, "movement during count", null);
        assertTrue(inventoryService.cells(inv.getId()).stream()
                .filter(c -> c.getLocation().getId().equals(a.getId()))
                .findFirst().orElseThrow().isHadMovementsDuringCount());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        inventoryService.finishCounting(inv.getId());
        InventoryLine line = lineFor(inv, a, variant);
        InventoryReason reason = reasonRepository.findByActiveTrueOrderByName().get(0);
        inventoryService.setLineReason(inv.getId(), line.getId(), reason.getId(), "test", admin.getUsername());
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> inventoryService.post(inv.getId(), admin.getUsername(), false));
        assertTrue(error.getMessage().contains("были движения"));
        inventoryService.post(inv.getId(), admin.getUsername(), true);
        assertEquals(InventoryService.POSTED, inventoryService.get(inv.getId()).getStatus());
    }

    @Test
    void insufficientCurrentStockRejectsInventoryWithoutPartialPosting() {
        stockService.receiveStock(variant, a, 5, admin, "opening").operation();
        Inventory inv = inventoryService.create("WAREHOUSE", warehouse.getId(), null, null, true, null, warehouseUser.getUsername());
        assertEquals(2, inventoryService.cells(inv.getId()).size());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        inventoryService.manual(inv.getId(), a.getId(), variant.getId(), 2, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), b.getId(), true, warehouseUser.getUsername());
        stockRepository.updateQtyAtomically(variant.getId(), a.getId(), -3);
        inventoryService.finishCounting(inv.getId());
        InventoryLine line = lineFor(inv, a, variant);
        InventoryReason reason = reasonRepository.findByActiveTrueOrderByName().get(0);
        inventoryService.setLineReason(inv.getId(), line.getId(), reason.getId(), "test", admin.getUsername());
        assertThrows(IllegalStateException.class, () -> inventoryService.post(inv.getId(), admin.getUsername(), false));
        assertEquals(InventoryService.REVIEW, inventoryService.get(inv.getId()).getStatus());
        assertEquals(2, stockRepository.findByVariantIdAndLocationId(variant.getId(), a.getId()).orElseThrow().getQty());
    }

    @Test
    void repeatedMarkingRefreshesExpectedQty() {
        stockService.receiveStock(variant, a, 5, admin, "opening").operation();
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        inventoryService.manual(inv.getId(), a.getId(), variant.getId(), 5, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        stockService.receiveStock(variant, a, 2, admin, "after first mark").operation();
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        InventoryLine line = lineFor(inv, a, variant);
        assertEquals(7, line.getExpectedQty());
        assertEquals(-2, line.getDiff());
    }

    private InventoryLine lineFor(Inventory inv, Location location, Variant variant) {
        return lineRepository.findByInventoryIdAndLocationIdAndVariantId(inv.getId(), location.getId(), variant.getId()).orElseThrow();
    }

    @Test
    void onlyManagersCanPostOrCancelAnotherUsersInventory() {
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        assertThrows(IllegalStateException.class, () -> inventoryService.cancel(inv.getId(), rep.getUsername()));
        assertEquals(InventoryService.DRAFT, inventoryService.get(inv.getId()).getStatus());
        Inventory second = inventoryService.create("CELL", b.getId(), null, null, true, null, warehouseUser.getUsername());
        assertDoesNotThrow(() -> inventoryService.cancel(second.getId(), admin.getUsername()));
    }

    private AppUser user(String username, String role) {
        AppUser u = new AppUser(); u.setUsername(username); u.setPassword("x"); u.setRole(role); u.setFullName(username);
        return userRepository.save(u);
    }
    private Location location(String code, String type, String rack, Integer shelf, Integer cell) {
        Location l = new Location(); l.setWarehouse(warehouse); l.setCode(code); l.setBarcode("2" + UUID.randomUUID().toString().replace("-", "").substring(0, 7));
        l.setType(type); l.setRackCode(rack); l.setShelfNumber(shelf); l.setCellNumber(cell); return locationRepository.save(l);
    }
}
