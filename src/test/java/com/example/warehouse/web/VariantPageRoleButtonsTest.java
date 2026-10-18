package com.example.warehouse.web;

import com.example.warehouse.catalog.Brand;
import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Variant;
import com.example.warehouse.catalog.repository.BrandRepository;
import com.example.warehouse.catalog.repository.ColorRepository;
import com.example.warehouse.catalog.repository.FrameModelRepository;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Карточку варианта открывают все роли, включая представителя (/variants/** — authenticated).
 * Но ссылка «К вариантам модели» ведёт в /dictionaries/**, куда представителю нельзя,
 * поэтому её быть не должно. То же касается кнопки печати этикеток: она доступна всем.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VariantPageRoleButtonsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private FrameModelRepository frameModelRepository;

    @Autowired
    private VariantRepository variantRepository;

    private Variant variant;

    @BeforeEach
    void setUp() {
        Brand brand = new Brand();
        brand.setName("Role Brand " + UUID.randomUUID());
        brand = brandRepository.save(brand);

        Color color = new Color();
        color.setCode("RC-" + UUID.randomUUID().toString().substring(0, 5));
        color.setName("Тестовый цвет");
        color = colorRepository.save(color);

        FrameModel model = new FrameModel();
        model.setBrand(brand);
        model.setCode("R-" + UUID.randomUUID().toString().substring(0, 5));
        model = frameModelRepository.save(model);

        variant = new Variant();
        variant.setFrameModel(model);
        variant.setColor(color);
        variant.setSizeLens(50);
        variant.setSizeBridge(18);
        variant.setSizeTemple(140);
        variant.setBarcode("9" + System.currentTimeMillis() % 1000000);
        variant = variantRepository.save(variant);
    }

    private String page(String url) throws Exception {
        String html = mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return html.replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeSeesVariantCardWithoutCatalogLink() throws Exception {
        String html = page("/variants/" + variant.getId());

        // Этикетки и карточка представителю нужны — остаются
        assertThat(html).contains("/variants/" + variant.getId() + "/print");
        assertThat(html).contains("/barcode/" + variant.getBarcode() + ".png");
        // А ссылку в справочники, куда доступа нет, показывать нельзя
        assertThat(html).doesNotContain("/dictionaries/models/");
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void managerSeesCatalogLinkInBreadcrumbs() throws Exception {
        String html = page("/variants/" + variant.getId());

        assertThat(html).contains("/dictionaries/models/" + variant.getFrameModel().getId() + "/variants");
    }
}
