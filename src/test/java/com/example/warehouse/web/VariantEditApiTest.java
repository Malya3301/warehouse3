package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.VariantService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VariantEditApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired BrandRepository brandRepository;
    @Autowired ColorRepository colorRepository;
    @Autowired ColorFinishRepository finishRepository;
    @Autowired FrameModelRepository modelRepository;
    @Autowired VariantRepository variantRepository;
    @Autowired VariantColorRepository variantColorRepository;

    Brand brand;
    FrameModel model;
    Color color;
    ColorFinish finish;
    Variant variant;
    String request;

    @BeforeEach
    void setUp() {
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        brand = new Brand(); brand.setName("API Brand " + random); brand = brandRepository.save(brand);
        model = new FrameModel(); model.setBrand(brand); model.setCode("AM" + random); model = modelRepository.save(model);
        color = new Color(); color.setName("API Color " + random); color.setCode("AC" + random); color = colorRepository.save(color);
        finish = finishRepository.findFirstByDefaultFinishTrueAndActiveTrue().orElseThrow();
        variant = new Variant();
        variant.setFrameModel(model); variant.setColor(color); variant.setSizeLens(52);
        variant.setSizeBridge(18); variant.setSizeTemple(140);
        variant.setBarcode("1" + UUID.randomUUID().toString().replace("-", "").substring(0, 7));
        variant.setColorsKey(color.getId() + ":" + finish.getId());
        variant = variantRepository.save(variant);
        VariantColor link = new VariantColor();
        link.setVariant(variant); link.setColor(color); link.setFinish(finish); link.setPosition(0);
        variantColorRepository.save(link);
        request = """
                {
                  "brandId": %d,
                  "newModelCode": "NEW-%s",
                  "colors": [{"colorId": %d, "finishId": %d}],
                  "sizeLens": 52,
                  "sizeBridge": 18,
                  "sizeTemple": 140,
                  "noSize": false,
                  "reason": "test"
                }
                """.formatted(brand.getId(), random, color.getId(), finish.getId());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminCanPreviewEditAndReadHistory() throws Exception {
        mockMvc.perform(get("/variants/" + variant.getId() + "/edit-data"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit-preview").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barcode").value(variant.getBarcode()))
                .andExpect(jsonPath("$.message").value("Изменения сохранены. Штрихкод остался прежним: " + variant.getBarcode()));
        mockMvc.perform(get("/variants/" + variant.getId() + "/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.history[0].field").value("Модель и бренд"))
                .andExpect(jsonPath("$.history[0].user").value("admin"));
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void managerCanUseEditEndpoints() throws Exception {
        mockMvc.perform(get("/variants/" + variant.getId() + "/edit-data"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit-preview").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseCannotUseEditEndpointsButCanOpenVariantPage() throws Exception {
        mockMvc.perform(get("/variants/" + variant.getId() + "/edit-data")).andExpect(status().isForbidden());
        mockMvc.perform(get("/variants/" + variant.getId() + "/history")).andExpect(status().isForbidden());
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit-preview").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        mockMvc.perform(get("/variants/" + variant.getId())).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeCannotUseEditEndpointsButCanOpenVariantPage() throws Exception {
        mockMvc.perform(get("/variants/" + variant.getId() + "/edit-data")).andExpect(status().isForbidden());
        mockMvc.perform(get("/variants/" + variant.getId() + "/history")).andExpect(status().isForbidden());
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit-preview").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        mockMvc.perform(get("/variants/" + variant.getId())).andExpect(status().isOk());
    }

    @Test
    void anonymousIsRedirectedAndPostWithoutCsrfIsRejected() throws Exception {
        mockMvc.perform(get("/variants/" + variant.getId() + "/edit-data")).andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit-preview")
                        .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit")
                        .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void noSizeSavesZeroSizeAndNewModelIsCreated() throws Exception {
        String noSizeRequest = request
                .replace("\"sizeLens\": 52", "\"sizeLens\": 90")
                .replace("\"sizeBridge\": 18", "\"sizeBridge\": 20")
                .replace("\"sizeTemple\": 140", "\"sizeTemple\": 150")
                .replace("\"noSize\": false", "\"noSize\": true");
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(noSizeRequest))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        assertEquals(0, variant.getSizeLens());
        assertEquals(0, variant.getSizeBridge());
        assertEquals(0, variant.getSizeTemple());
        FrameModel changed = variant.getFrameModel();
        org.junit.jupiter.api.Assertions.assertNotNull(changed);
        assertTrue(modelRepository.findByBrandIdAndCode(brand.getId(), changed.getCode()).isPresent());
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void badSizeIsRejected() throws Exception {
        String bad = request.replace("\"sizeLens\": 52", "\"sizeLens\": 90");
        mockMvc.perform(post("/variants/" + variant.getId() + "/edit").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ширина линзы должна быть от 30 до 70 мм (например, 52)"));
    }
}
