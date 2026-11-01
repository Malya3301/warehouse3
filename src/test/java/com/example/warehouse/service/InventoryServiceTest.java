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
        stockService.receiveStock(variant, a, 5, admin, "opening");
        stockService.receiveStock(variant, showcase, 9, admin, "showcase");
        Inventory inv = inventoryService.create("WAREHOUSE", warehouse.getId(), null, null, true, null, warehouseUser.getUsername());
        assertEquals(2, inventoryService.cells(inv.getId()).size());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        InventoryLine line = inventoryService.lines(inv.getId()).stream().filter(l -> l.getLocation().getId().equals(a.getId())).findFirst().orElseThrow();
        assertEquals(5, line.getExpectedQty());
        assertThrows(IllegalStateException.class, () -> inventoryService.create("CELL", a.getId(), null, null, true, null, admin.getUsername()));
    }

    @Test
    void activeInventoryBlocksEveryMovementAndCancelReleasesLock() {
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> stockService.receiveStock(variant, a, 1, admin, "blocked"));
        assertTrue(error.getMessage().contains("инвентаризации №"));
        inventoryService.cancel(inv.getId(), warehouseUser.getUsername());
        assertDoesNotThrow(() -> stockService.receiveStock(variant, a, 1, admin, "after cancel"));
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
    void postingUsesCurrentQtyAndPersistsInventoryMovementAndReason() {
        stockService.receiveStock(variant, a, 8, admin, "opening");
        Inventory inv = inventoryService.create("CELL", a.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inv.getId(), warehouseUser.getUsername());
        // Simulates an external change that bypassed the app-level inventory lock.
        stockRepository.upsertQty(variant.getId(), a.getId(), 2);
        InventoryLine line = inventoryService.lines(inv.getId()).get(0);
        inventoryService.manual(inv.getId(), a.getId(), variant.getId(), 6, warehouseUser.getUsername());
        inventoryService.markCell(inv.getId(), a.getId(), true, warehouseUser.getUsername());
        inventoryService.finishCounting(inv.getId());
        assertThrows(IllegalStateException.class, () -> inventoryService.post(inv.getId(), warehouseUser.getUsername()));
        InventoryReason reason = reasonRepository.findByActiveTrueOrderByName().get(0);
        inventoryService.setLineReason(inv.getId(), line.getId(), reason.getId(), "counted", admin.getUsername());
        inventoryService.post(inv.getId(), admin.getUsername());
        assertEquals(6, stockRepository.findByVariantIdAndLocationId(variant.getId(), a.getId()).orElseThrow().getQty());
        Operation operation = operationRepository.findAll().stream().filter(o -> o.getInventory() != null && o.getInventory().getId().equals(inv.getId())).findFirst().orElseThrow();
        assertEquals("INVENTORY", operation.getType());
        assertNotNull(operation.getComment());
        assertEquals(inv.getId(), operation.getInventory().getId());
        assertTrue(movementRepository.findByOperationId(operation.getId()).stream().anyMatch(m -> m.getDelta() == -4));
        assertThrows(IllegalStateException.class, () -> inventoryService.cancel(inv.getId(), admin.getUsername()));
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
