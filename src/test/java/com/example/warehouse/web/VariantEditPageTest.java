package com.example.warehouse.web;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.Brand;
import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.ColorFinish;
import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Variant;
import com.example.warehouse.catalog.VariantChange;
import com.example.warehouse.catalog.VariantColor;
import com.example.warehouse.catalog.repository.AppUserRepository;
import com.example.warehouse.catalog.repository.BrandRepository;
import com.example.warehouse.catalog.repository.ColorFinishRepository;
import com.example.warehouse.catalog.repository.ColorRepository;
import com.example.warehouse.catalog.repository.FrameModelRepository;
import com.example.warehouse.catalog.repository.VariantChangeRepository;
import com.example.warehouse.catalog.repository.VariantColorRepository;
import com.example.warehouse.catalog.repository.VariantRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Интерфейс правки варианта, этап 2: история изменений на карточке,
 * типы отделки в справочниках для окна правки и доступность самого окна.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VariantEditPageTest {

    @Autowired MockMvc mockMvc;
    @Autowired BrandRepository brandRepository;
    @Autowired ColorRepository colorRepository;
    @Autowired ColorFinishRepository finishRepository;
    @Autowired FrameModelRepository modelRepository;
    @Autowired VariantRepository variantRepository;
    @Autowired VariantChangeRepository changeRepository;
    @Autowired VariantColorRepository variantColorRepository;
    @Autowired AppUserRepository userRepository;

    Variant variant;
    AppUser manager;

    @BeforeEach
    void setUp() {
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        Brand brand = new Brand();
        brand.setName("Page Brand " + random);
        brand = brandRepository.save(brand);

        Color color = new Color();
        color.setName("Page Color " + random);
        color.setCode("PC" + random);
        color = colorRepository.save(color);

        FrameModel model = new FrameModel();
        model.setBrand(brand);
        model.setCode("PM" + random);
        model = modelRepository.save(model);

        ColorFinish finish = finishRepository.findFirstByDefaultFinishTrueAndActiveTrue().orElseThrow();

        variant = new Variant();
        variant.setFrameModel(model);
        variant.setColor(color);
        variant.setSizeLens(52);
        variant.setSizeBridge(18);
        variant.setSizeTemple(140);
        variant.setBarcode("1" + random + "00");
        variant.setColorsKey(color.getId() + ":" + finish.getId());
        variant = variantRepository.save(variant);

        VariantColor link = new VariantColor();
        link.setVariant(variant);
        link.setColor(color);
        link.setFinish(finish);
        link.setPosition(0);
        variant.addVariantColor(link);
        variant = variantRepository.save(variant);

        manager = new AppUser();
        manager.setUsername("page_manager_" + random);
        manager.setPassword("x");
        manager.setRole("MANAGER");
        manager = userRepository.save(manager);

        VariantChange change = new VariantChange();
        change.setVariant(variant);
        change.setUser(manager);
        change.setField("COLORS");
        change.setOldValue("Чёрный");
        change.setNewValue("Красный глянец");
        change.setReason("покупатель попросил");
        changeRepository.save(change);
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void variantPageShowsChangeHistoryWithAuthorAndValues() throws Exception {
        String html = mockMvc.perform(get("/variants/" + variant.getId()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("История изменений");
        // «Что» — человеческое название поля, а не код COLORS
        assertThat(html).contains("Цвет и тип отделки");
        assertThat(html).contains("Чёрный");
        assertThat(html).contains("Красный глянец");
        assertThat(html).contains(manager.getUsername());
        // Заголовок колонки «Стало» и пустое состояние не должны появляться вместе с данными
        assertThat(html).doesNotContain("Изменений пока не было");
        // Порядок блоков: история идёт перед «Последними движениями»
        assertThat(html.indexOf("История изменений"))
                .isLessThan(html.indexOf("Последние движения"));
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void variantPageShowsEmptyHistoryState() throws Exception {
        Variant fresh = new Variant();
        fresh.setFrameModel(variant.getFrameModel());
        fresh.setColor(variant.getColor());
        fresh.setSizeLens(54);
        fresh.setSizeBridge(18);
        fresh.setSizeTemple(145);
        fresh.setBarcode("1" + UUID.randomUUID().toString().replace("-", "").substring(0, 7));
        fresh.setColorsKey(variant.getColorsKey());
        fresh = variantRepository.save(fresh);

        String html = mockMvc.perform(get("/variants/" + fresh.getId()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Изменений пока не было");
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void managerSeesEditButtonAndModal() throws Exception {
        String html = mockMvc.perform(get("/variants/" + variant.getId()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"variantEditBtn\"");
        assertThat(html).contains("id=\"variantEditModal\"");
        assertThat(html).contains("id=\"veColorRows\"");
        assertThat(html).contains("id=\"vePreviewBtn\"");
        assertThat(html).contains("id=\"veSaveBtn\"");
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseDoesNotSeeEditButtonOrModalButSeesPage() throws Exception {
        String html = mockMvc.perform(get("/variants/" + variant.getId()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).doesNotContain("id=\"variantEditBtn\"");
        assertThat(html).doesNotContain("id=\"variantEditModal\"");
        // Страница по-прежнему показывает остатки и движения
        assertThat(html).contains("Последние движения");
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void refsContainActiveFinishes() throws Exception {
        mockMvc.perform(get("/dictionaries/api/refs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finishes").isArray())
                .andExpect(jsonPath("$.finishes[0].id").exists())
                .andExpect(jsonPath("$.finishes[0].name").exists())
                .andExpect(jsonPath("$.finishes[0].default").exists());
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void editDataReturnsColorsWithFinishIds() throws Exception {
        mockMvc.perform(get("/variants/" + variant.getId() + "/edit-data"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variant.colors[0].colorId").exists())
                .andExpect(jsonPath("$.variant.colors[0].finishId").exists());
    }
}
