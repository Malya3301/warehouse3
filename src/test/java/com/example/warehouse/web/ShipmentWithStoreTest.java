package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.StockService;
import com.example.warehouse.service.StoreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Тесты интеграции выгрузки со справочником магазинов:
 * 1. Выгрузка с выбранным активным магазином: store_id сохраняется в operations.
 * 2. Выгрузка без магазина (только recipient свободным текстом) по-прежнему работает.
 * 3. Выгрузка с несуществующим storeId отклоняется с понятным сообщением (редирект + flash-ошибка).
 * 4. Выгрузка с архивным storeId отклоняется («Магазин в архиве»).
 * 5. На странице /shipments/new передаётся список активных магазинов в модель.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ShipmentWithStoreTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private StoreService storeService;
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
    private StockService stockService;
    @Autowired
    private OperationRepository operationRepository;

    private Store activeStore;
    private Store archivedStore;
    private Variant variant;
    private Location location;

    @BeforeEach
    void setUp() {
        activeStore = storeService.create("Магазин-" + UUID.randomUUID().toString().substring(0, 6),
                "Адрес", "+7999", "Заметка");
        archivedStore = storeService.create("Архивный-" + UUID.randomUUID().toString().substring(0, 6),
                null, null, null);
        storeService.archive(archivedStore.getId());

        var warehouse = new Warehouse();
        warehouse.setName("WH-" + UUID.randomUUID());
        warehouse.setType("WAREHOUSE");
        warehouse = warehouseRepository.save(warehouse);

        location = new Location();
        location.setWarehouse(warehouse);
        location.setCode("C-" + UUID.randomUUID().toString().substring(0, 4));
        location.setRackCode("A");
        location.setShelfNumber(1);
        location.setCellNumber(1);
        location.setType("SHELF");
        location.setBarcode(String.valueOf(locationRepository.nextBarcodeSequence()));
        location = locationRepository.save(location);

        var brand = new Brand();
        brand.setName("Brand-" + UUID.randomUUID());
        brand = brandRepository.save(brand);

        var model = new FrameModel();
        model.setBrand(brand);
        model.setCode("MOD-" + UUID.randomUUID().toString().substring(0, 4));
        model = frameModelRepository.save(model);

        var color = new Color();
        color.setName("Col-" + UUID.randomUUID().toString().substring(0, 4));
        color.setCode("C-" + UUID.randomUUID().toString().substring(0, 5));
        color = colorRepository.save(color);

        variant = new Variant();
        variant.setFrameModel(model);
        variant.setColor(color);
        variant.setSizeLens(50);
        variant.setSizeBridge(18);
        variant.setSizeTemple(140);
        variant.setBarcode(String.valueOf(variantRepository.getNextVariantBarcodeSeq()));
        variant = variantRepository.save(variant);

        var admin = appUserRepository.findByUsername("admin").orElseThrow();
        stockService.receiveStock(variant, location, 10, admin, "Первоначальный приход").operation();
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void shipmentNewPageContainsStoresInModel() throws Exception {
        mockMvc.perform(get("/shipments/new"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("stores"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void shipmentWithStoreSavesStoreIdInOperation() throws Exception {
        var result = mockMvc.perform(post("/shipments").with(csrf())
                        .param("storeId", String.valueOf(activeStore.getId()))
                        .param("recipient", "Светлана")
                        .param("lines[0].variantId", String.valueOf(variant.getId()))
                        .param("lines[0].locationId", String.valueOf(location.getId()))
                        .param("lines[0].qty", "2"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String redirected = result.getResponse().getRedirectedUrl();
        assertNotNull(redirected);
        assertTrue(redirected.matches("^/shipments/\\d+/done$"));
        Long opId = Long.parseLong(redirected.replace("/shipments/", "").replace("/done", ""));

        Operation op = operationRepository.findById(opId).orElseThrow();
        assertEquals("SHIPMENT", op.getType());
        assertNotNull(op.getStore());
        assertEquals(activeStore.getId(), op.getStore().getId());
        assertEquals("Светлана", op.getRecipient());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void shipmentWithoutStoreWorksWithRecipientOnly() throws Exception {
        var result = mockMvc.perform(post("/shipments").with(csrf())
                        .param("recipient", "Только текст")
                        .param("lines[0].variantId", String.valueOf(variant.getId()))
                        .param("lines[0].locationId", String.valueOf(location.getId()))
                        .param("lines[0].qty", "1"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String redirected = result.getResponse().getRedirectedUrl();
        Long opId = Long.parseLong(redirected.replace("/shipments/", "").replace("/done", ""));
        Operation op = operationRepository.findById(opId).orElseThrow();
        assertNull(op.getStore());
        assertEquals("Только текст", op.getRecipient());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void shipmentWithArchivedStoreRejected() throws Exception {
        mockMvc.perform(post("/shipments").with(csrf())
                        .param("storeId", String.valueOf(archivedStore.getId()))
                        .param("lines[0].variantId", String.valueOf(variant.getId()))
                        .param("lines[0].locationId", String.valueOf(location.getId()))
                        .param("lines[0].qty", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shipments/new"))
                .andExpect(flash().attributeExists("error"))
                .andExpect(flash().attributeExists("shipmentForm"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void shipmentWithNonexistentStoreRejected() throws Exception {
        mockMvc.perform(post("/shipments").with(csrf())
                        .param("storeId", "9999999")
                        .param("lines[0].variantId", String.valueOf(variant.getId()))
                        .param("lines[0].locationId", String.valueOf(location.getId()))
                        .param("lines[0].qty", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shipments/new"))
                .andExpect(flash().attributeExists("error"));
    }
}
