package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class VariantEditServiceTest {


    @Autowired VariantEditService editService;
    @Autowired VariantService variantService;
    @Autowired BrandRepository brandRepository;
    @Autowired ColorRepository colorRepository;
    @Autowired ColorFinishRepository finishRepository;
    @Autowired FrameModelRepository modelRepository;
    @Autowired VariantRepository variantRepository;
    @Autowired VariantColorRepository variantColorRepository;
    @Autowired VariantChangeRepository changeRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired AppUserRepository userRepository;
    @Autowired StockService stockService;
    @Autowired StockRepository stockRepository;
    @Autowired OperationRepository operationRepository;
    @Autowired MovementRepository movementRepository;
    @Autowired InventoryService inventoryService;

    AppUser admin;
    AppUser manager;
    AppUser warehouseUser;
    AppUser representative;
    Brand brand;
    Brand otherBrand;
    FrameModel model;
    FrameModel otherModel;
    Color color;
    Color secondColor;
    ColorFinish defaultFinish;
    ColorFinish glossy;
    Variant variant;
    Location cell;

    @BeforeEach
    void setUp() {
        admin = user("edit_admin", "ADMIN");
        manager = user("edit_manager", "MANAGER");
        warehouseUser = user("edit_wh", "WAREHOUSE");
        representative = user("edit_rep", "REPRESENTATIVE");
        brand = brand("Edit Brand");
        otherBrand = brand("Edit Other Brand");
        model = model(brand, "E" + random());
        otherModel = model(otherBrand, "O" + random());
        color = color("Чёрный");
        secondColor = color("Красный");
        defaultFinish = finishRepository.findFirstByDefaultFinishTrueAndActiveTrue().orElseThrow();
        glossy = new ColorFinish();
        glossy.setName("Глянец " + random());
        glossy.setSortOrder(999);
        glossy.setDefaultFinish(false);
        glossy.setActive(true);
        glossy = finishRepository.save(glossy);
        variant = variant(model, color, defaultFinish, 52, 18, 140);
        cell = cell();
    }

    @Test
    void changesColorsAndFinishAndWritesHistory() {
        VariantEditService.UpdateRequest request = request(model, secondColor, glossy, 52, 18, 140);
        VariantEditService.UpdateResult result = editService.apply(variant, request, manager, null);

        String expectedLabel = secondColor.getName() + " " + glossy.getName().toLowerCase(java.util.Locale.forLanguageTag("ru"));
        assertEquals(expectedLabel, result.variant().getColorsLabel());
        assertEquals(1, result.variant().getVariantColors().size());
        assertEquals(secondColor.getId(), result.variant().getColor().getId());
        VariantChange change = changeRepository.findTop50ByVariantIdOrderByCreatedAtDescIdDesc(variant.getId()).get(0);
        assertEquals(VariantEditService.FIELD_COLORS, change.getField());
        assertEquals(color.getName(), change.getOldValue());
        assertEquals(expectedLabel, change.getNewValue());
        assertEquals(manager.getUsername(), change.getUser().getUsername());
    }

    @Test
    void changesSizeAndNoSize() {
        VariantEditService.UpdateResult result = editService.apply(variant, request(model, color, defaultFinish, 54, 19, 145), manager, null);
        assertEquals(54, result.variant().getSizeLens());
        assertEquals(19, result.variant().getSizeBridge());
        assertEquals(145, result.variant().getSizeTemple());

        VariantEditService.UpdateResult noSize = editService.apply(variant, request(model, color, defaultFinish, 0, 0, 0), manager, null);
        assertEquals(0, noSize.variant().getSizeLens());
        assertEquals(0, noSize.variant().getSizeBridge());
        assertEquals(0, noSize.variant().getSizeTemple());
    }

    @Test
    void changesModelAndBrandAndKeepsBarcodeStockAndMovements() {
        stockService.receiveStock(variant, cell, 3, admin, "opening");
        String barcode = variant.getBarcode();
        long operationCount = operationRepository.count();
        long movementCount = movementRepository.count();

        VariantEditService.UpdateResult result = editService.apply(variant, request(otherModel, color, defaultFinish, 52, 18, 140), manager, null);

        assertEquals(otherModel.getId(), result.variant().getFrameModel().getId());
        assertEquals(barcode, result.variant().getBarcode());
        assertEquals(3, stockRepository.findByVariantIdAndLocationId(variant.getId(), cell.getId()).orElseThrow().getQty());
        assertEquals(operationCount, operationRepository.count());
        assertEquals(movementCount, movementRepository.count());
        VariantChange change = changeRepository.findTop50ByVariantIdOrderByCreatedAtDescIdDesc(variant.getId()).get(0);
        assertEquals(VariantEditService.FIELD_MODEL, change.getField());
        assertEquals(brand.getName() + " " + model.getCode(), change.getOldValue());
        assertEquals(otherBrand.getName() + " " + otherModel.getCode(), change.getNewValue());
        assertTrue(stockService.checkDiscrepancies().isEmpty());
    }

    @Test
    void cellConflictListsCellAndNeighbour() {
        FrameModel neighbourModel = model(otherBrand, "N" + random());
        Variant neighbour = variant(neighbourModel, color, defaultFinish, 52, 18, 140);
        stockService.receiveStock(neighbour, cell, 2, admin, "neighbour opening");
        // Прямая фикстура, а не StockService: через сервис такое состояние не создать —
        // приёмка запрещает класть в ячейку вторую модель. Тест воспроизводит исторические
        // данные (нарушение правила «1 ячейка = 1 модель»), возникшие до введения проверки,
        // и проверяет, что правка варианта находит этот конфликт и не пропускает его.
        stockRepository.upsertQty(variant.getId(), cell.getId(), 1);

        VariantEditService.Preview preview = editService.preview(variant, request(otherModel, color, defaultFinish, 52, 18, 140), manager);

        assertEquals(1, preview.cellConflicts().size());
        assertTrue(preview.cellConflicts().get(0).contains(cell.getCode()));
        assertTrue(preview.cellConflicts().get(0).contains(otherBrand.getName() + " " + neighbourModel.getCode()));
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> editService.apply(variant, request(otherModel, color, defaultFinish, 52, 18, 140), manager, null));
        assertTrue(exception.getMessage().contains(cell.getCode()));
    }

    @Test
    void duplicateIsRejectedWithClearMessageAndBarcodeDoesNotChange() {
        Variant duplicate = variant(model, secondColor, defaultFinish, 52, 18, 140);
        String barcode = variant.getBarcode();
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> editService.apply(variant, request(model, secondColor, defaultFinish, 52, 18, 140), manager, null));
        assertEquals(barcode, variant.getBarcode());
        assertTrue(exception.getMessage().contains("Такой вариант уже есть"));
        assertTrue(exception.getMessage().contains(duplicate.getBarcode()));
    }

    @Test
    void activeInventoryWarningIsReturnedForCellWithStock() {
        stockService.receiveStock(variant, cell, 2, admin, "opening");
        Inventory inventory = inventoryService.create("CELL", cell.getId(), null, null, true, null, warehouseUser.getUsername());
        inventoryService.start(inventory.getId(), warehouseUser.getUsername());

        VariantEditService.Preview preview = editService.preview(variant, request(model, secondColor, defaultFinish, 52, 18, 140), manager);
        assertEquals(1, preview.inventoryWarnings().size());
        assertTrue(preview.inventoryWarnings().get(0).contains("инвентаризации №" + inventory.getNumber()));

        VariantEditService.UpdateResult result = editService.apply(variant, request(model, secondColor, defaultFinish, 52, 18, 140), manager, null);
        assertEquals(1, result.inventoryWarnings().size());
        assertTrue(result.inventoryWarnings().get(0).contains("инвентаризации №" + inventory.getNumber()));
    }

    @Test
    void onlyAdminAndManagerCanUseService() {
        VariantEditService.UpdateRequest request = request(model, secondColor, defaultFinish, 52, 18, 140);
        editService.apply(variant, request, admin, null);
        assertThrows(IllegalStateException.class, () -> editService.preview(variant, request, warehouseUser));
        assertThrows(IllegalStateException.class, () -> editService.preview(variant, request, representative));
        assertThrows(IllegalStateException.class, () -> editService.preview(variant, request, null));
    }

    @Test
    void sizeValidationUsesVariantServiceRules() {
        assertThrows(IllegalArgumentException.class,
                () -> editService.preview(variant, request(model, color, defaultFinish, 80, 18, 140), manager));
        assertThrows(IllegalArgumentException.class,
                () -> editService.preview(variant, request(model, color, defaultFinish, 52, 40, 140), manager));
        assertThrows(IllegalArgumentException.class,
                () -> editService.preview(variant, request(model, color, defaultFinish, 52, 18, 200), manager));
    }

    private VariantEditService.UpdateRequest request(FrameModel targetModel, Color targetColor, ColorFinish finish,
                                  int lens, int bridge, int temple) {
        return new VariantEditService.UpdateRequest(targetModel, List.of(new VariantService.ColorChoice(targetColor, finish, 0)),
                lens, bridge, temple, "test");
    }

    private AppUser user(String prefix, String role) {
        return userRepository.findByUsername(prefix + "_" + random()).orElseGet(() -> {
            AppUser created = new AppUser();
            created.setUsername(prefix + "_" + random());
            created.setPassword("hash");
            created.setRole(role);
            created.setFullName("Тест " + prefix);
            return userRepository.save(created);
        });
    }

    private Brand brand(String prefix) {
        Brand created = new Brand();
        created.setName(prefix + " " + random());
        return brandRepository.save(created);
    }

    private FrameModel model(Brand owner, String code) {
        FrameModel created = new FrameModel();
        created.setBrand(owner);
        created.setCode(code);
        return modelRepository.save(created);
    }

    private Color color(String name) {
        Color created = new Color();
        created.setName(name + " " + random());
        created.setCode("C" + random());
        return colorRepository.save(created);
    }

    private Variant variant(FrameModel owner, Color variantColor, ColorFinish finish, int lens, int bridge, int temple) {
        Variant created = new Variant();
        created.setFrameModel(owner);
        created.setColor(variantColor);
        created.setSizeLens(lens);
        created.setSizeBridge(bridge);
        created.setSizeTemple(temple);
        created.setBarcode("1" + UUID.randomUUID().toString().replace("-", "").substring(0, 7));
        created.setColorsKey(variantColor.getId() + ":" + finish.getId());
        created = variantRepository.save(created);
        VariantColor link = new VariantColor();
        link.setVariant(created);
        link.setColor(variantColor);
        link.setFinish(finish);
        link.setPosition(0);
        variantColorRepository.save(link);
        created.addVariantColor(link);
        return created;
    }

    private Location cell() {
        Warehouse warehouse = new Warehouse();
        warehouse.setName("Edit WH " + random());
        warehouse.setType("WAREHOUSE");
        warehouse = warehouseRepository.save(warehouse);
        Location created = new Location();
        created.setWarehouse(warehouse);
        created.setCode("E-" + random());
        created.setRackCode("E");
        created.setShelfNumber(1);
        created.setCellNumber(1);
        created.setType("SHELF");
        created.setBarcode("2" + UUID.randomUUID().toString().replace("-", "").substring(0, 7));
        return locationRepository.save(created);
    }

    private static String random() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
