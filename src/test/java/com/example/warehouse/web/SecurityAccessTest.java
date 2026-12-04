package com.example.warehouse.web;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/**
 * Серверная проверка прав для каждой роли. Скрытие кнопок в шаблонах — только удобство:
 * даже прямой запрос по адресу должен получать отказ.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityAccessTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwords;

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
        mockMvc.perform(get("/shipments/new")).andExpect(status().isOk());
        mockMvc.perform(get("/stock/transfer")).andExpect(status().isOk());
        mockMvc.perform(get("/locations/labels")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseCannotChangeLayoutOrClearStockInBulk() throws Exception {
        mockMvc.perform(post("/warehouses/1/racks").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/warehouses/1/cells/1/clear").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/locations/1/archive").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/locations/1/responsible").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(get("/reports/stock-movements.xlsx")).andExpect(status().isForbidden());
        mockMvc.perform(get("/reports/stock-movements.csv")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeCannotOpenStockScreens() throws Exception {
        mockMvc.perform(get("/stock/receive")).andExpect(status().isForbidden());
        mockMvc.perform(get("/stock/overview")).andExpect(status().isForbidden());
        mockMvc.perform(get("/warehouses")).andExpect(status().isForbidden());
        mockMvc.perform(get("/dictionaries")).andExpect(status().isForbidden());
        mockMvc.perform(get("/locations/api/cells").param("warehouseId", "1")).andExpect(status().isForbidden());
        mockMvc.perform(get("/locations/labels")).andExpect(status().isForbidden());
        mockMvc.perform(get("/locations/suitcases")).andExpect(status().isForbidden());
        mockMvc.perform(post("/locations/1/responsible").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(get("/shipments")).andExpect(status().isForbidden());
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
        mockMvc.perform(post("/warehouses/1/racks").with(csrf())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/admin/backups")).andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/backups").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminCanOpenBackupsAndPostWithCsrf() throws Exception {
        mockMvc.perform(get("/admin/backups")).andExpect(status().isOk());
        mockMvc.perform(post("/admin/backups")).andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/backups").with(csrf())).andExpect(redirectedUrl("/admin/backups"));
        mockMvc.perform(get("/admin/migrate/colors")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(post("/admin/migrate/colors")).andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void inactiveUserCannotSignInWithCorrectPassword() throws Exception {
        var user = new AppUser();
        user.setUsername("disabled-test-user");
        user.setRole("WAREHOUSE");
        user.setPassword(passwords.encode("test-password"));
        user.setActive(false);
        users.saveAndFlush(user);

        mockMvc.perform(formLogin().user(user.getUsername()).password("test-password"))
                .andExpect(redirectedUrl("/login?error"));
        user.setActive(true);
        users.saveAndFlush(user);
        mockMvc.perform(formLogin().user(user.getUsername()).password("test-password"))
                .andExpect(redirectedUrl("/"));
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
