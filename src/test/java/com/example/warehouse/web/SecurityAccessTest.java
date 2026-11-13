package com.example.warehouse.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Серверная проверка прав для каждой роли. Скрытие кнопок в шаблонах — только удобство:
 * даже прямой запрос по адресу должен получать отказ.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityAccessTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseCannotOpenCatalog() throws Exception {
        mockMvc.perform(get("/dictionaries")).andExpect(status().isForbidden());
        mockMvc.perform(get("/dictionaries/brands")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseCanWorkWithStock() throws Exception {
        mockMvc.perform(get("/stock/receive")).andExpect(status().isOk());
        mockMvc.perform(get("/stock/overview")).andExpect(status().isOk());
        mockMvc.perform(get("/warehouses")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeCannotOpenStockScreens() throws Exception {
        mockMvc.perform(get("/stock/receive")).andExpect(status().isForbidden());
        mockMvc.perform(get("/stock/overview")).andExpect(status().isForbidden());
        mockMvc.perform(get("/warehouses")).andExpect(status().isForbidden());
        mockMvc.perform(get("/dictionaries")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeCannotClearCellEvenWithCsrfToken() throws Exception {
        mockMvc.perform(post("/warehouses/1/cells/1/clear").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeCannotCreateBrand() throws Exception {
        mockMvc.perform(post("/dictionaries/brands").with(csrf()).param("name", "Взлом"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void managerCanOpenCatalogAndStock() throws Exception {
        mockMvc.perform(get("/dictionaries")).andExpect(status().isOk());
        mockMvc.perform(get("/stock/receive")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void inventoryEndpointsAreGoneForAllRoles() throws Exception {
        // Подсистема удалена: ссылок нет, а прямые адреса больше не работают.
        mockMvc.perform(get("/inventory")).andExpect(status().isNotFound());
        mockMvc.perform(post("/inventory/1/post").with(csrf())).andExpect(status().isNotFound());
        mockMvc.perform(get("/inventory/new")).andExpect(status().isNotFound());
        mockMvc.perform(post("/inventory").with(csrf()).param("areaType", "CELL").param("areaId", "1"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseInventoryEndpointIsGone() throws Exception {
        mockMvc.perform(get("/inventory")).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeInventoryEndpointIsGone() throws Exception {
        mockMvc.perform(get("/inventory")).andExpect(status().isNotFound());
    }

    @Test
    void anonymousInventoryEndpointIsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/inventory")).andExpect(status().is3xxRedirection());
    }

    @Test
    void anonymousIsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/dictionaries")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/stock/receive")).andExpect(status().is3xxRedirection());
    }
}
