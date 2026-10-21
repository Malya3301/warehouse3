package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.StoreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Тесты контроллеров StoreApiController и CatalogApiController (задача А):
 * - добавление магазина через JSON-API (успех, дубль);
 * - создание варианта через /dictionaries/api/variants (успех, дубль, несколько размеров);
 * - права доступа:
 *     /dictionaries/** закрыт для WAREHOUSE и REPRESENTATIVE;
 *     /api/stores (быстрое добавление и список) открыт для WAREHOUSE;
 *     REPRESENTATIVE не имеет доступа ни к /dictionaries/**, ни к /api/stores.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StoreAndVariantApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private StoreService storeService;
    @Autowired
    private BrandRepository brandRepository;
    @Autowired
    private FrameModelRepository frameModelRepository;
    @Autowired
    private ColorRepository colorRepository;
    @Autowired
    private VariantRepository variantRepository;

    private Brand brand;
    private FrameModel model;
    private Color color;

    @BeforeEach
    void setUp() {
        brand = new Brand();
        brand.setName("Brand-" + UUID.randomUUID());
        brand = brandRepository.save(brand);

        model = new FrameModel();
        model.setBrand(brand);
        model.setCode("MOD-" + UUID.randomUUID().toString().substring(0, 4));
        model = frameModelRepository.save(model);

        color = new Color();
        color.setName("Col-" + UUID.randomUUID().toString().substring(0, 4));
        color.setCode("C-" + UUID.randomUUID().toString().substring(0, 5));
        color = colorRepository.save(color);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void createStoreViaApiSuccess() throws Exception {
        String name = "Салон " + UUID.randomUUID().toString().substring(0, 5);
        mockMvc.perform(post("/dictionaries/stores").with(csrf())
                        .param("name", name)
                        .param("address", "ул. Мира, 1")
                        .param("phone", "+7 900 111-22-33"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok", is(true)))
                .andExpect(jsonPath("$.store.name", is(name)))
                .andExpect(jsonPath("$.store.address", is("ул. Мира, 1")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void duplicateStoreViaApiReturnsBadRequestWithMessage() throws Exception {
        String name = "Салон Дубликат " + UUID.randomUUID().toString().substring(0, 5);
        storeService.create(name, null, null, null);

        mockMvc.perform(post("/dictionaries/stores").with(csrf())
                        .param("name", name.toUpperCase()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok", is(false)))
                .andExpect(jsonPath("$.message", containsString("уже есть в списке")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void quickVariantCreateSingleSuccess() throws Exception {
        mockMvc.perform(post("/dictionaries/api/variants").with(csrf())
                        .param("brandId", String.valueOf(brand.getId()))
                        .param("modelId", String.valueOf(model.getId()))
                        .param("colorId", String.valueOf(color.getId()))
                        .param("sizeLens", "52")
                        .param("sizeBridge", "18")
                        .param("sizeTemple", "140"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok", is(true)))
                .andExpect(jsonPath("$.variants", hasSize(1)))
                .andExpect(jsonPath("$.variants[0].outcome", is("CREATED")))
                .andExpect(jsonPath("$.variants[0].barcode", notNullValue()))
                .andExpect(jsonPath("$.variants[0].barcodeUrl", containsString("/barcode/")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void quickVariantCreateBatchWithMultipleSizes() throws Exception {
        mockMvc.perform(post("/dictionaries/api/variants").with(csrf())
                        .param("brandId", String.valueOf(brand.getId()))
                        .param("modelId", String.valueOf(model.getId()))
                        .param("colorId", String.valueOf(color.getId()))
                        .param("sizeLens", "50", "52", "54")
                        .param("sizeBridge", "18", "18", "18")
                        .param("sizeTemple", "140", "140", "140"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok", is(true)))
                .andExpect(jsonPath("$.variants", hasSize(3)))
                .andExpect(jsonPath("$.variants[0].outcome", is("CREATED")))
                .andExpect(jsonPath("$.variants[1].outcome", is("CREATED")))
                .andExpect(jsonPath("$.variants[2].outcome", is("CREATED")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void quickVariantDuplicateReportsExisting() throws Exception {
        // Создаём первый раз
        mockMvc.perform(post("/dictionaries/api/variants").with(csrf())
                        .param("brandId", String.valueOf(brand.getId()))
                        .param("modelId", String.valueOf(model.getId()))
                        .param("colorId", String.valueOf(color.getId()))
                        .param("sizeLens", "53")
                        .param("sizeBridge", "18")
                        .param("sizeTemple", "140"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants[0].outcome", is("CREATED")));

        // Повторный запрос — сообщает EXISTS, второй штрихкод не генерируется
        mockMvc.perform(post("/dictionaries/api/variants").with(csrf())
                        .param("brandId", String.valueOf(brand.getId()))
                        .param("modelId", String.valueOf(model.getId()))
                        .param("colorId", String.valueOf(color.getId()))
                        .param("sizeLens", "53")
                        .param("sizeBridge", "18")
                        .param("sizeTemple", "140"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants[0].outcome", is("EXISTS")))
                .andExpect(jsonPath("$.message", containsString("уже есть")));
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseCanUseQuickStoreApiFromShipment() throws Exception {
        String name = "Магазин для отгрузки " + UUID.randomUUID().toString().substring(0, 5);
        mockMvc.perform(post("/api/stores").with(csrf())
                        .param("name", name)
                        .param("address", "Складской тупик"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok", is(true)))
                .andExpect(jsonPath("$.store.name", is(name)));

        mockMvc.perform(get("/api/stores"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", not(empty())));
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseCannotAccessDictionaries() throws Exception {
        mockMvc.perform(get("/dictionaries/stores")).andExpect(status().isForbidden());
        mockMvc.perform(post("/dictionaries/stores").with(csrf()).param("name", "X"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/dictionaries/api/variants").with(csrf())
                        .param("brandId", "1")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeCannotAccessStoresApiOrDictionaries() throws Exception {
        mockMvc.perform(get("/dictionaries/stores")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/stores")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/stores").with(csrf()).param("name", "X"))
                .andExpect(status().isForbidden());
    }
}
