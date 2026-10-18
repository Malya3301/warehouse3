package com.example.warehouse.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Шаг 7, исправление 400: битая форма выгрузки не должна отдавать белую страницу.
 * Любой сбой привязки или «undefined» в идентификаторах — это редирект на
 * /shipments/new с flash-сообщением и сохранённой формой.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ShipmentFormBindingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void undefinedLocationIdRedirectsWithMessageNot400() throws Exception {
        mockMvc.perform(post("/shipments").with(csrf())
                        .param("recipient", "Магазин")
                        .param("lines[0].variantId", "14")
                        .param("lines[0].locationId", "undefined")
                        .param("lines[0].qty", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shipments/new"))
                .andExpect(flash().attributeExists("error"))
                .andExpect(flash().attributeExists("shipmentForm"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void nonNumericQtyRedirectsWithMessageNot400() throws Exception {
        // qty остался int — битое число ловит привязка, но страницу не роняет (ExceptionHandler)
        mockMvc.perform(post("/shipments").with(csrf())
                        .param("lines[0].variantId", "14")
                        .param("lines[0].locationId", "1")
                        .param("lines[0].qty", "много"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shipments/new"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void unknownVariantIdRedirectsWithMessageNot400() throws Exception {
        mockMvc.perform(post("/shipments").with(csrf())
                        .param("lines[0].variantId", "999999")
                        .param("lines[0].locationId", "1")
                        .param("lines[0].qty", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shipments/new"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeStillForbidden() throws Exception {
        mockMvc.perform(post("/shipments").with(csrf())
                        .param("lines[0].variantId", "14")
                        .param("lines[0].locationId", "1")
                        .param("lines[0].qty", "1"))
                .andExpect(status().isForbidden());
    }
}
