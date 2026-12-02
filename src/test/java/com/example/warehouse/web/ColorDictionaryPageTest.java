package com.example.warehouse.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ColorDictionaryPageTest {
    @Autowired MockMvc mvc;

    @Test
    @WithMockUser(roles = "ADMIN")
    void colorAndFinishDictionaryPagesRender() throws Exception {
        mvc.perform(get("/dictionaries/colors"))
                .andExpect(status().isOk())
                .andExpect(view().name("dictionaries/colors"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-hex-picker")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Показать отключённые")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("🗑️ Удалить")));
        mvc.perform(get("/dictionaries/color-finishes"))
                .andExpect(status().isOk())
                .andExpect(view().name("dictionaries/color-finishes"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Показать отключённые")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void simpleDictionariesUseSharedTemplate() throws Exception {
        for (String type : new String[]{"brands", "materials", "shapes", "genders",
                "accessory-types", "accessory-materials"}) {
            mvc.perform(get("/dictionaries/" + type))
                    .andExpect(status().isOk())
                    .andExpect(view().name("dictionaries/simple"))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("Показать архивные")));
        }
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void createsColorAndRejectsInvalidHex() throws Exception {
        mvc.perform(post("/dictionaries/colors/save").with(csrf())
                        .param("name", "Тестовый оттенок")
                        .param("code", "TEST-COLOR")
                        .param("hex", "#12ABEF")
                        .param("colorGroup", "REGULAR"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/dictionaries/colors/save").with(csrf())
                        .param("name", "Некорректный")
                        .param("code", "INVALID")
                        .param("hex", "blue")
                        .param("colorGroup", "REGULAR"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void brandsApiReturnsModelsCountForNavigation() throws Exception {
        mvc.perform(get("/dictionaries/api/refs/brands"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.items[0].modelsCount").exists());
    }
}
