package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.StockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Тесты автоштрихкода в приёмке (эндпоинт POST /stock/quick-variant, печать, приёмка):
 * - создание варианта для печати не создаёт остатков и движений;
 * - идемпотентность: повторный запрос возвращает тот же код, sequence не расходуется;
 * - архивированный вариант восстанавливается из архива;
 * - приёмка после генерации использует тот же вариант без дублирования;
 * - приёмка нескольких размеров;
 * - неверный размер отклоняется с понятным сообщением (400 Bad Request);
 * - проверка прав (ADMIN, MANAGER, WAREHOUSE — OK; REPRESENTATIVE — 403; без CSRF — 403);
 * - картинка штрихкода /barcode/{code}.png доступна для кладовщика.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class QuickVariantApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BrandRepository brandRepository;
    @Autowired
    private FrameModelRepository frameModelRepository;
    @Autowired
    private ColorRepository colorRepository;
    @Autowired
    private VariantRepository variantRepository;
    @Autowired
    private StockRepository stockRepository;
    @Autowired
    private MovementRepository movementRepository;
    @Autowired
    private WarehouseRepository warehouseRepository;
    @Autowired
    private LocationRepository locationRepository;
    @Autowired
    private AppUserRepository appUserRepository;
    @Autowired
    private ColorFinishRepository colorFinishRepository;
    @Autowired
    private OperationRepository operationRepository;
    @Autowired
    private StockService stockService;

    private Brand brand;
    private FrameModel model;
    private Color color;
    private Location cell;

    @BeforeEach
    void setUp() {
        appUserRepository.findByUsername("warehouse_user").orElseGet(() -> {
            AppUser u = new AppUser();
            u.setUsername("warehouse_user");
            u.setPassword("secret");
            u.setRole("WAREHOUSE");
            return appUserRepository.save(u);
        });

        brand = new Brand();
        brand.setName("Brand-" + UUID.randomUUID());
        brand = brandRepository.save(brand);

        model = new FrameModel();
        model.setBrand(brand);
        model.setCode("MD-" + UUID.randomUUID().toString().substring(0, 4));
        model = frameModelRepository.save(model);

        color = new Color();
        color.setName("Color-" + UUID.randomUUID().toString().substring(0, 4));
        color.setCode("C-" + UUID.randomUUID().toString().substring(0, 4));
        color = colorRepository.save(color);

        Warehouse wh = new Warehouse();
        wh.setName("Склад-" + UUID.randomUUID().toString().substring(0, 5));
        wh.setType("WAREHOUSE");
        wh = warehouseRepository.save(wh);

        cell = new Location();
        cell.setWarehouse(wh);
        cell.setCode("C-1-1-" + UUID.randomUUID().toString().substring(0, 4));
        cell.setRackCode("C");
        cell.setShelfNumber(1);
        cell.setCellNumber(1);
        cell.setType("SHELF");
        cell.setBarcode("2" + (System.currentTimeMillis() % 10000000));
        cell = locationRepository.save(cell);
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failedBarcodePreparationDoesNotLeaveBrandOrColor() throws Exception {
        String brandName = "ROLLBACK-" + UUID.randomUUID();
        String colorName = "Rollback Color " + UUID.randomUUID().toString().substring(0, 8);
        String colorCode = "R" + UUID.randomUUID().toString().substring(0, 7);
        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "newBrandName": "%s",
                                  "colors": [{"name": "%s", "code": "%s", "hex": "#123456"}]
                                }
                                """.formatted(brandName, colorName, colorCode)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("модель")));
        assertTrue(brandRepository.findByNameIgnoreCase(brandName).isEmpty());
        assertTrue(colorRepository.findByName(colorName).isEmpty());
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void quickVariantReturnsExistingVariantWithoutChangingDatabase() throws Exception {
        Variant existing = new Variant();
        existing.setFrameModel(model);
        existing.setColor(color);
        existing.setColorsKey(color.getId() + ":1");
        existing.setSizeLens(52);
        existing.setSizeBridge(18);
        existing.setSizeTemple(140);
        existing.setBarcode("1" + (System.currentTimeMillis() % 1_000_000));
        existing = variantRepository.save(existing);
        long variantsBefore = variantRepository.count();

        String jsonPayload = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d,
                    "sizeLens": 52,
                    "sizeBridge": 18,
                    "sizeTemple": 140
                }
                """, brand.getId(), model.getId(), color.getId());
        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome", is("EXISTS")))
                .andExpect(jsonPath("$.badge", is("Вариант уже есть")))
                .andExpect(jsonPath("$.barcode", is(existing.getBarcode())))
                .andExpect(jsonPath("$.variantId", is(existing.getId().intValue())));

        assertEquals(variantsBefore, variantRepository.count());
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void quickVariantCreatesVariantWithoutStockOrMovements() throws Exception {
        String jsonPayload = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d,
                    "sizeLens": 52,
                    "sizeBridge": 18,
                    "sizeTemple": 140
                }
                """, brand.getId(), model.getId(), color.getId());

        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok", is(true)))
                .andExpect(jsonPath("$.outcome", is("CREATED")))
                .andExpect(jsonPath("$.badge", is("Новый вариант")))
                .andExpect(jsonPath("$.barcode", startsWith("1")))
                .andExpect(jsonPath("$.barcodeUrl", startsWith("/barcode/1")))
                .andExpect(jsonPath("$.printUrl", startsWith("/variants/")));

        Variant created = variantRepository.findByFrameModelAndColorAndSize(model, color, 52, 18, 140).orElseThrow();
        assertFalse(created.isArchived());
        assertTrue(stockRepository.findByVariantId(created.getId()).isEmpty(),
                "Остаток в stock не должен создаваться при печати штрихкода");
        assertTrue(movementRepository.findByVariantIdOrderByOperationCreatedAtDesc(created.getId()).isEmpty(),
                "Движения movement не должны создаваться при печати штрихкода");
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void quickVariantForNewModelCreatesModelAndVariant() throws Exception {
        String modelCode = "NEW-MODEL-" + UUID.randomUUID().toString().substring(0, 5);
        String jsonPayload = String.format("""
                {
                    "brandId": %d,
                    "newModelCode": "%s",
                    "existingColorId": %d,
                    "sizeLens": 52,
                    "sizeBridge": 18,
                    "sizeTemple": 140
                }
                """, brand.getId(), modelCode, color.getId());
        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome", is("CREATED")))
                .andExpect(jsonPath("$.barcode", startsWith("1")))
                .andExpect(jsonPath("$.variantId", org.hamcrest.Matchers.notNullValue()));
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void quickVariantRestoresArchivedVariant() throws Exception {
        Variant archived = new Variant();
        archived.setFrameModel(model);
        archived.setColor(color);
        archived.setColorsKey(color.getId() + ":1");
        archived.setSizeLens(54);
        archived.setSizeBridge(17);
        archived.setSizeTemple(140);
        archived.setBarcode("18" + (System.currentTimeMillis() % 1000000));
        archived.setArchived(true);
        archived = variantRepository.save(archived);

        String jsonPayload = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d,
                    "sizeLens": 54,
                    "sizeBridge": 17,
                    "sizeTemple": 140
                }
                """, brand.getId(), model.getId(), color.getId());

        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome", is("RESTORED")))
                .andExpect(jsonPath("$.badge", is("Возвращён из архива")))
                .andExpect(jsonPath("$.barcode", is(archived.getBarcode())));

        assertFalse(variantRepository.findById(archived.getId()).orElseThrow().isArchived(),
                "Архивированный вариант должен восстанавливаться");
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void repeatedQuickVariantRequestsReturnSameBarcodeWithoutNewVariant() throws Exception {
        String jsonPayload = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d,
                    "sizeLens": 50,
                    "sizeBridge": 19,
                    "sizeTemple": 145
                }
                """, brand.getId(), model.getId(), color.getId());

        String response1 = mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome", is("CREATED")))
                .andReturn().getResponse().getContentAsString();
        long sequenceAfterCreate = jdbcTemplate.queryForObject(
                "SELECT last_value FROM seq_barcode_variant", Long.class);

        String response2 = mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome", is("EXISTS")))
                .andExpect(jsonPath("$.badge", is("Вариант уже есть")))
                .andReturn().getResponse().getContentAsString();
        long sequenceAfterRepeat = jdbcTemplate.queryForObject(
                "SELECT last_value FROM seq_barcode_variant", Long.class);
        assertEquals(sequenceAfterCreate, sequenceAfterRepeat,
                "Повторный findOrCreate не должен расходовать sequence штрихкодов");
        assertEquals(barcodeFrom(response1), barcodeFrom(response2));

        long count = variantRepository.findAll().stream()
                .filter(v -> v.getFrameModel().getId().equals(model.getId())
                        && v.getColor().getId().equals(color.getId())
                        && v.getSizeLens() == 50)
                .count();
        assertEquals(1, count, "Дубликат варианта не должен создаваться");
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void receiveAfterQuickVariantUsesSameVariantWithoutDuplicate() throws Exception {
        String jsonPayload = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d,
                    "sizeLens": 53,
                    "sizeBridge": 18,
                    "sizeTemple": 142
                }
                """, brand.getId(), model.getId(), color.getId());

        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome", is("CREATED")));

        Variant created = variantRepository.findByFrameModelAndColorAndSize(model, color, 53, 18, 142).orElseThrow();
        String expectedBarcode = created.getBarcode();

        mockMvc.perform(post("/stock/receive").with(csrf())
                        .param("brandId", String.valueOf(brand.getId()))
                        .param("existingModelId", String.valueOf(model.getId()))
                        .param("existingColorId", String.valueOf(color.getId()))
                        .param("sizeLens", "53")
                        .param("sizeBridge", "18")
                        .param("sizeTemple", "142")
                        .param("qty", "7")
                        .param("locationId", String.valueOf(cell.getId()))
                        .param("comment", "Приёмка после наклейки"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/stock/receive"));

        long variantsCount = variantRepository.findAll().stream()
                .filter(v -> v.getFrameModel().getId().equals(model.getId())
                        && v.getColor().getId().equals(color.getId())
                        && v.getSizeLens() == 53)
                .count();
        assertEquals(1, variantsCount, "После приёмки не должен создаваться второй вариант");
        Stock stock = stockRepository.findByVariantIdAndLocationId(created.getId(), cell.getId()).orElseThrow();
        assertEquals(7, stock.getQty(), "Остаток должен быть равен принятому количеству");
        assertEquals(expectedBarcode, variantRepository.findById(created.getId()).orElseThrow().getBarcode());
    }

    private String barcodeFrom(String json) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("\\\"barcode\\\":\\\"(\\d+)\\\"").matcher(json);
        assertTrue(matcher.find(), "Ответ должен содержать штрихкод: " + json);
        return matcher.group(1);
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void receiveMultiSizeSuccess() throws Exception {
        mockMvc.perform(post("/stock/receive").with(csrf())
                        .param("brandId", String.valueOf(brand.getId()))
                        .param("existingModelId", String.valueOf(model.getId()))
                        .param("existingColorId", String.valueOf(color.getId()))
                        .param("sizeLens", "50", "52")
                        .param("sizeBridge", "18", "18")
                        .param("sizeTemple", "140", "145")
                        .param("lineQty", "3", "5")
                        .param("locationId", String.valueOf(cell.getId()))
                        .param("comment", "Приёмка нескольких размеров"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/stock/receive"));

        Variant v1 = variantRepository.findByFrameModelAndColorAndSize(model, color, 50, 18, 140).orElseThrow();
        Variant v2 = variantRepository.findByFrameModelAndColorAndSize(model, color, 52, 18, 145).orElseThrow();

        assertEquals(3, stockRepository.findByVariantIdAndLocationId(v1.getId(), cell.getId()).orElseThrow().getQty());
        assertEquals(5, stockRepository.findByVariantIdAndLocationId(v2.getId(), cell.getId()).orElseThrow().getQty());
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void receiveRejectsDuplicateColorFinishPairAndDuplicateSizes() throws Exception {
        Long finishId = colorFinishRepository.findFirstByDefaultFinishTrueAndActiveTrue().orElseThrow().getId();
        mockMvc.perform(post("/stock/receive").with(csrf())
                        .param("brandId", brand.getId().toString())
                        .param("existingModelId", model.getId().toString())
                        .param("colorIds", color.getId().toString(), color.getId().toString())
                        .param("finishIds", finishId.toString(), finishId.toString())
                        .param("sizeLens", "50").param("sizeBridge", "18").param("sizeTemple", "140")
                        .param("noSize", "false").param("lineQty", "2")
                        .param("locationId", cell.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("Одинаковая пара")));

        mockMvc.perform(post("/stock/receive").with(csrf())
                        .param("brandId", brand.getId().toString())
                        .param("existingModelId", model.getId().toString())
                        .param("colorIds", color.getId().toString()).param("finishIds", finishId.toString())
                        .param("sizeLens", "51", "51").param("sizeBridge", "18", "18")
                        .param("sizeTemple", "140", "140").param("noSize", "false", "false")
                        .param("lineQty", "2", "3").param("locationId", cell.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("такой размер уже указан")));
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failureOnLastReceiveRowRollsBackVariantsOperationsMovementsAndStock() throws Exception {
        long operationsBefore = operationRepository.count();
        long movementsBefore = movementRepository.count();
        long variantsBefore = variantRepository.count();
        mockMvc.perform(post("/stock/receive").with(csrf())
                        .param("brandId", brand.getId().toString())
                        .param("existingModelId", model.getId().toString())
                        .param("colorIds", color.getId().toString()).param("finishIds", "")
                        .param("sizeLens", "50", "52").param("sizeBridge", "18", "18")
                        .param("sizeTemple", "140", "145").param("noSize", "false", "false")
                        .param("lineQty", "2", "не число").param("locationId", cell.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("количество целым числом")));
        assertEquals(operationsBefore, operationRepository.count());
        assertEquals(movementsBefore, movementRepository.count());
        assertEquals(variantsBefore, variantRepository.count());
        assertTrue(stockRepository.findAll().stream().noneMatch(s -> s.getLocation().getId().equals(cell.getId())));
    }

    @Test
    @WithMockUser(username = "representative", roles = "REPRESENTATIVE")
    void representativeCannotSubmitReceive() throws Exception {
        mockMvc.perform(post("/stock/receive").with(csrf()).param("brandId", brand.getId().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void receiveRejectsInvalidDimensionsAndOccupiedCell() throws Exception {
        Long finishId = colorFinishRepository.findFirstByDefaultFinishTrueAndActiveTrue().orElseThrow().getId();
        mockMvc.perform(post("/stock/receive").with(csrf())
                        .param("brandId", brand.getId().toString())
                        .param("existingModelId", model.getId().toString())
                        .param("colorIds", color.getId().toString()).param("finishIds", finishId.toString())
                        .param("sizeLens", "29").param("sizeBridge", "18").param("sizeTemple", "140")
                        .param("noSize", "false").param("lineQty", "1")
                        .param("locationId", cell.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("размеры вне диапазона")));

        Brand otherBrand = new Brand();
        otherBrand.setName("Other-" + UUID.randomUUID());
        otherBrand = brandRepository.save(otherBrand);
        FrameModel otherModel = new FrameModel();
        otherModel.setBrand(otherBrand);
        otherModel.setCode("Other-" + UUID.randomUUID().toString().substring(0, 5));
        otherModel = frameModelRepository.save(otherModel);
        Variant otherVariant = new Variant();
        otherVariant.setFrameModel(otherModel);
        otherVariant.setColor(color);
        otherVariant.setSizeLens(51);
        otherVariant.setSizeBridge(18);
        otherVariant.setSizeTemple(140);
        otherVariant.setBarcode("1" + (System.currentTimeMillis() % 1_000_000));
        otherVariant = variantRepository.save(otherVariant);
        AppUser user = appUserRepository.findByUsername("warehouse_user").orElseThrow();
        stockService.receiveStock(otherVariant, cell, 1, user, "test occupancy");

        mockMvc.perform(post("/stock/receive").with(csrf())
                        .param("brandId", brand.getId().toString())
                        .param("existingModelId", model.getId().toString())
                        .param("colorIds", color.getId().toString()).param("finishIds", finishId.toString())
                        .param("sizeLens", "52").param("sizeBridge", "18").param("sizeTemple", "140")
                        .param("noSize", "false").param("lineQty", "1")
                        .param("locationId", cell.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("уже находится другая модель")));
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void receiveWithoutCsrfShowsFriendlyExpiredPage() throws Exception {
        mockMvc.perform(post("/stock/receive"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/error/403"));
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void invalidSizeRejectedWithFriendlyMessage() throws Exception {
        // Недопустимая ширина линзы (меньше 30)
        String badLens = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d,
                    "sizeLens": 10,
                    "sizeBridge": 18,
                    "sizeTemple": 140
                }
                """, brand.getId(), model.getId(), color.getId());

        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badLens))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok", is(false)))
                .andExpect(jsonPath("$.message", containsString("Ширина линзы")));

        // Недопустимая дужка (больше 160)
        String badTemple = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d,
                    "sizeLens": 52,
                    "sizeBridge": 18,
                    "sizeTemple": 200
                }
                """, brand.getId(), model.getId(), color.getId());

        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badTemple))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok", is(false)))
                .andExpect(jsonPath("$.message", containsString("Дужка")));
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void missingRequiredFieldsRejected() throws Exception {
        // Без бренда
        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {
                            "existingModelId": 1,
                            "existingColorId": 1
                        }
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok", is(false)))
                .andExpect(jsonPath("$.message", containsString("Выберите бренд")));

        // Без модели
        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                        {
                            "brandId": %d,
                            "existingColorId": %d
                        }
                        """, brand.getId(), color.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok", is(false)))
                .andExpect(jsonPath("$.message", containsString("модель")));

        // Без цвета
        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                        {
                            "brandId": %d,
                            "existingModelId": %d
                        }
                        """, brand.getId(), model.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok", is(false)))
                .andExpect(jsonPath("$.message", containsString("цвет")));
    }

    @Test
    void securityRolesAndCsrf() throws Exception {
        String payload = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d
                }
                """, brand.getId(), model.getId(), color.getId());

        // 1. Без CSRF — 403 Forbidden
        mockMvc.perform(post("/stock/quick-variant")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // 2. Анонимный с CSRF — редирект на /login (302)
        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().is3xxRedirection());

        for (String role : List.of("ADMIN", "MANAGER", "WAREHOUSE")) {
            mockMvc.perform(post("/stock/quick-variant").with(user("role-test").roles(role)).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeForbidden() throws Exception {
        String payload = String.format("""
                {
                    "brandId": %d,
                    "existingModelId": %d,
                    "existingColorId": %d
                }
                """, brand.getId(), model.getId(), color.getId());

        mockMvc.perform(post("/stock/quick-variant").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "warehouse_user", roles = "WAREHOUSE")
    void barcodeImageAccessibleForWarehouse() throws Exception {
        Variant v = new Variant();
        v.setFrameModel(model);
        v.setColor(color);
        v.setBarcode("19" + (System.currentTimeMillis() % 1000000));
        v = variantRepository.save(v);

        mockMvc.perform(get("/barcode/" + v.getBarcode() + ".png"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", startsWith("image/png")));
    }
}
