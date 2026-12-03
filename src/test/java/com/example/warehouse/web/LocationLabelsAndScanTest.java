package com.example.warehouse.web;

import com.example.warehouse.catalog.Brand;
import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Variant;
import com.example.warehouse.catalog.Warehouse;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.ScanService;
import com.example.warehouse.service.StockService;
import com.example.warehouse.web.dto.ScanResult;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * Шаг 8: печать этикеток ячеек, поиск по коду ячейки и правило «1 ячейка = 1 модель»
 * при приёмке по отсканированному коду.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LocationLabelsAndScanTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private LocationRepository locationRepository;
    @Autowired
    private WarehouseRepository warehouseRepository;
    @Autowired
    private StockRepository stockRepository;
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
    private ScanService scanService;
    @Autowired
    private StockService stockService;
    @Autowired
    private EntityManager entityManager;

    private Warehouse warehouse;
    private Location shelfA1;

    @BeforeEach
    void setUp() {
        warehouse = new Warehouse();
        warehouse.setName("Этикетки-склад " + UUID.randomUUID());
        warehouse.setType("WAREHOUSE");
        warehouse = warehouseRepository.save(warehouse);

        shelfA1 = newCell("A", 1, 1);
        newCell("A", 1, 2);
        newCell("B", 1, 1);
    }

    private Location newCell(String rack, int shelf, int cellNumber) {
        Location cell = new Location();
        cell.setWarehouse(warehouse);
        cell.setRackCode(rack);
        cell.setShelfNumber(shelf);
        cell.setCellNumber(cellNumber);
        cell.setCode(rack + "-" + shelf + "-" + cellNumber + "-" + UUID.randomUUID().toString().substring(0, 4));
        cell.setType("SHELF");
        cell.setBarcode(String.valueOf(locationRepository.nextBarcodeSequence()));
        return locationRepository.save(cell);
    }

    private Location newSuitcase(AppUser responsible) {
        var suitcase = new Location();
        suitcase.setWarehouse(warehouse);
        suitcase.setCode("C-" + UUID.randomUUID().toString().substring(0, 7));
        suitcase.setType("SUITCASE");
        suitcase.setBarcode(Long.toString(3_000_000_000L + locationRepository.nextBarcodeSequence()));
        suitcase.setResponsibleUser(responsible);
        return locationRepository.save(suitcase);
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void managerCanAssignExistingSuitcaseToAnActiveRepresentative() throws Exception {
        var suitcase = newSuitcase(null);
        var representative = appUserRepository.findByUsername("rep").orElseThrow();
        var admin = appUserRepository.findByUsername("admin").orElseThrow();
        String path = "/locations/" + suitcase.getId() + "/responsible";
        String list = mockMvc.perform(get("/locations/suitcases"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(list).contains(suitcase.getCode(), "Без представителя");
        mockMvc.perform(get("/locations/{id}", suitcase.getId())).andExpect(status().isOk());
        mockMvc.perform(post(path).param("responsibleId", representative.getId().toString()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(path).with(csrf()).param("responsibleId", admin.getId().toString()))
                .andExpect(status().is3xxRedirection());
        entityManager.refresh(suitcase);
        assertNull(suitcase.getResponsibleUser());
        mockMvc.perform(post(path).with(csrf()).param("responsibleId", representative.getId().toString()))
                .andExpect(status().is3xxRedirection());
        entityManager.refresh(suitcase);
        assertEquals(representative.getId(), suitcase.getResponsibleUser().getId());
        mockMvc.perform(post(path).with(csrf()).param("responsibleId", ""))
                .andExpect(status().is3xxRedirection());
        entityManager.refresh(suitcase);
        assertNull(suitcase.getResponsibleUser());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeOnlySeesAssignedSuitcaseAcrossPagesAndScanner() throws Exception {
        var representative = appUserRepository.findByUsername("rep").orElseThrow();
        var admin = appUserRepository.findByUsername("admin").orElseThrow();
        var own = newSuitcase(representative);
        var other = newSuitcase(admin);
        var unassigned = newSuitcase(null);
        Brand brand = new Brand();
        brand.setName("Чемодан-бренд " + UUID.randomUUID());
        brand = brandRepository.save(brand);
        Color color = new Color();
        color.setCode("ST-" + UUID.randomUUID().toString().substring(0, 5));
        color.setName("Тестовый цвет");
        color = colorRepository.save(color);
        Variant variant = newVariant(newModel(brand, "ST"), color, 50);
        stockService.receiveStock(variant, shelfA1, 12, admin, null);
        stockService.transferVariant(variant, shelfA1, own, 3, admin, null);
        stockService.transferVariant(variant, shelfA1, other, 4, admin, null);

        String list = mockMvc.perform(get("/locations/my-suitcases"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(list).contains(own.getCode()).doesNotContain(other.getCode(), unassigned.getCode());
        String details = mockMvc.perform(get("/locations/{id}", own.getId()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(details).contains(variant.getBarcode())
                .doesNotContain("/locations/labels", "Последние движения", "/warehouses/");
        for (var restricted : java.util.List.of(other, unassigned, shelfA1)) {
            mockMvc.perform(get("/locations/{id}", restricted.getId())).andExpect(status().isNotFound());
            mockMvc.perform(get("/api/scan/{code}", restricted.getBarcode()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.found").value(false));
        }
        mockMvc.perform(get("/api/scan/{code}", own.getBarcode()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalQty").value(3))
                .andExpect(jsonPath("$.items[0].barcode").value(variant.getBarcode()));
        mockMvc.perform(get("/api/scan/{code}", variant.getBarcode()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalQty").value(5))
                .andExpect(jsonPath("$.suitcaseQty").value(3))
                .andExpect(jsonPath("$.cells.length()").value(1))
                .andExpect(jsonPath("$.cells[0].code").value(own.getCode()));
        String card = mockMvc.perform(get("/variants/{id}", variant.getId()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(card).contains(own.getCode())
                .doesNotContain(other.getCode(), shelfA1.getCode(), "Последние движения");
    }

    /** Скан кода ячейки показывает её содержимое (шаг 6, проверка на реальных кодах из sequence). */
    @Test
    void scannedCellCodeShowsContent() {
        var user = appUserRepository.findByUsername("admin").orElseThrow();
        Brand brand = new Brand();
        brand.setName("Этикетка-бренд " + UUID.randomUUID());
        brand = brandRepository.save(brand);
        Color color = new Color();
        color.setCode("LC-" + UUID.randomUUID().toString().substring(0, 5));
        color.setName("Тестовый цвет");
        color = colorRepository.save(color);
        FrameModel model = new FrameModel();
        model.setBrand(brand);
        model.setCode("LM-" + UUID.randomUUID().toString().substring(0, 5));
        model = frameModelRepository.save(model);
        Variant variant = new Variant();
        variant.setFrameModel(model);
        variant.setColor(color);
        variant.setSizeLens(50);
        variant.setSizeBridge(18);
        variant.setSizeTemple(140);
        variant.setBarcode(String.valueOf(variantRepository.getNextVariantBarcodeSeq()));
        variant = variantRepository.save(variant);

        stockService.receiveStock(variant, shelfA1, 7, user, "Проверка скана ячейки");

        ScanResult result = scanService.scan(shelfA1.getBarcode());
        assertTrue(result.found());
        assertEquals("CELL", result.type());
        assertEquals(shelfA1.getCode(), result.title());
        assertEquals(7, result.totalQty());
        assertEquals(1, result.items().size());
        assertEquals(model.getId(), result.items().get(0).modelId());
        assertEquals(variant.getBarcode(), result.items().get(0).barcode());
    }

    /** Префикс 3 (чемоданы) зарезервирован: понятный «Неизвестный код», без падения. */
    @Test
    void suitcasePrefixIsUnknownNotAnError() {
        ScanResult result = scanService.scan("3000001");
        assertFalse(result.found());
        assertEquals("Неизвестный код", result.title());
    }

    /**
     * Правило «1 ячейка = 1 модель» при приёмке по скану: ячейку выбирают по отсканированному
     * коду, но проверка всё равно серверная — StockService не даст положить чужую модель.
     */
    @Test
    void scannedCellStillRejectsAnotherModel() {
        var user = appUserRepository.findByUsername("admin").orElseThrow();

        Brand brand = new Brand();
        brand.setName("Правило-бренд " + UUID.randomUUID());
        brand = brandRepository.save(brand);
        Color color = new Color();
        color.setCode("RC-" + UUID.randomUUID().toString().substring(0, 5));
        color.setName("Цвет");
        color = colorRepository.save(color);

        FrameModel modelA = newModel(brand, "PA");
        FrameModel modelB = newModel(brand, "PB");

        Variant variantA = newVariant(modelA, color, 50);
        Variant variantB = newVariant(modelB, color, 52);

        stockService.receiveStock(variantA, shelfA1, 3, user, "Приём модели A");

        // Ячейка выбрана по скану её кода — сервер проверяет модель и отказывает.
        ScanResult scanned = scanService.scan(shelfA1.getBarcode());
        assertTrue(scanned.found());
        assertEquals(modelA.getId(), scanned.items().get(0).modelId());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> stockService.receiveStock(variantB, shelfA1, 2, user, "Приём модели B"));
        assertTrue(ex.getMessage().contains("уже находится другая модель"));
        assertEquals(3, stockRepository.findByVariantIdAndLocationId(variantA.getId(), shelfA1.getId())
                .orElseThrow().getQty());
    }

    private FrameModel newModel(Brand brand, String prefix) {
        FrameModel model = new FrameModel();
        model.setBrand(brand);
        model.setCode(prefix + "-" + UUID.randomUUID().toString().substring(0, 5));
        return frameModelRepository.save(model);
    }

    private Variant newVariant(FrameModel model, Color color, int lens) {
        Variant v = new Variant();
        v.setFrameModel(model);
        v.setColor(color);
        v.setSizeLens(lens);
        v.setSizeBridge(18);
        v.setSizeTemple(140);
        v.setBarcode(String.valueOf(variantRepository.getNextVariantBarcodeSeq()));
        return variantRepository.save(v);
    }

    /** Печать этикеток всего стеллажа: на каждой этикетке только штрихкод картинкой и название ячейки. */
    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void printLabelsForWholeRackUsesBarcodeImagesOnly() throws Exception {
        String html = mockMvc.perform(get("/locations/labels")
                        .param("warehouseId", String.valueOf(warehouse.getId()))
                        .param("rackCode", "A")
                        .param("size", "40x30"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("/barcode/" + shelfA1.getBarcode() + ".png");
        assertThat(html).contains(shelfA1.getCode());
        assertThat(html).contains("size: 20mm 30mm").doesNotContain("size: 40mm 30mm");
        // Этикетка ячейки не должна устаревать: ни ссылок на модели, ни остатков по ячейкам.
        assertThat(html).doesNotContain("/variants/");
        assertThat(html).doesNotContain("(пусто)");
    }

    /** Выбор нескольких ячеек галочками (ids) и страница выбора без параметров. */
    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void printLabelsForSelectedCells() throws Exception {
        String html = mockMvc.perform(get("/locations/labels")
                        .param("ids", String.valueOf(shelfA1.getId())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains(shelfA1.getCode());

        // Без параметров — страница выбора склада/стеллажа/полки.
        String chooser = mockMvc.perform(get("/locations/labels"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(chooser).contains("Печать штрихкодов ячеек");
        assertThat(chooser).contains("20 × 30 мм").doesNotContain("id=\"sizeSelect\"");
    }

    /** Выгрузка из шага 7 не сломана: страница печати варианта по-прежнему открывается. */
    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void variantPrintPageStillWorks() throws Exception {
        // На чистой тестовой БД вариантов может не быть — создаём свой.
        Brand brand = new Brand();
        brand.setName("Печать-бренд " + UUID.randomUUID());
        brand = brandRepository.save(brand);
        Color color = new Color();
        color.setCode("PC-" + UUID.randomUUID().toString().substring(0, 5));
        color.setName("Цвет");
        color = colorRepository.save(color);
        Variant variant = newVariant(newModel(brand, "PP"), color, 50);

        String html = mockMvc.perform(get("/variants/" + variant.getId() + "/print"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("class=\"label-brand\"")
                .contains("class=\"label-code\"")
                .contains("class=\"label-colors\"")
                .contains("class=\"label-num\"")
                .contains("size: 20mm 30mm")
                .contains("width:");
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void printLabelsHideSizeRowForNoSizeVariant() throws Exception {
        Brand brand = new Brand();
        brand.setName("NoSize-" + UUID.randomUUID());
        brand = brandRepository.save(brand);
        Color color = new Color();
        color.setCode("NS-" + UUID.randomUUID().toString().substring(0, 5));
        color.setName("Чёрный");
        color = colorRepository.save(color);
        Variant variant = newVariant(newModel(brand, "NS"), color, 0);
        variant.setSizeBridge(0);
        variant.setSizeTemple(0);
        variant = variantRepository.save(variant);

        String html = mockMvc.perform(get("/variants/" + variant.getId() + "/print"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).doesNotContain("class=\"label-size\"")
                .contains("class=\"label-brand\"")
                .contains("class=\"label-code\"");
    }
}
