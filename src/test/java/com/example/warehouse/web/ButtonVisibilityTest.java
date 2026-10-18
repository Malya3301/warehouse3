package com.example.warehouse.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Кнопки и разделы не показываются роли, которой сервер не разрешает действие.
 *
 * Проверка идёт по ссылкам (href), а не по русскому тексту, чтобы тест не зависел
 * от кодировки ответа. Сами права по-прежнему проверяются в SecurityConfig —
 * здесь проверяется только то, что шаблон их учитывает.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ButtonVisibilityTest {

    @Autowired
    private MockMvc mockMvc;

    /** HTML без комментариев: в комментариях шаблона встречаются те же пути. */
    private String page(String url) throws Exception {
        String html = mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return html.replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminSeesAllWorkLinks() throws Exception {
        String html = page("/");

        assertThat(html).contains("/dictionaries");
        assertThat(html).contains("/warehouses");
        assertThat(html).contains("/stock/receive");
        assertThat(html).contains("/stock/overview");
        assertThat(html).contains("/stock/reconciliation");
    }

    @Test
    @WithMockUser(username = "warehouse", roles = "WAREHOUSE")
    void warehouseDoesNotSeeCatalogLinks() throws Exception {
        String html = page("/");

        assertThat(html).doesNotContain("/dictionaries");
        assertThat(html).contains("/warehouses");
        assertThat(html).contains("/stock/receive");
        assertThat(html).contains("/stock/reconciliation");
    }

    @Test
    @WithMockUser(username = "rep", roles = "REPRESENTATIVE")
    void representativeSeesNoWorkLinks() throws Exception {
        String html = page("/");

        assertThat(html).doesNotContain("/dictionaries");
        assertThat(html).doesNotContain("/warehouses");
        assertThat(html).doesNotContain("/stock/receive");
        assertThat(html).doesNotContain("/stock/overview");
        assertThat(html).doesNotContain("/stock/reconciliation");
    }
}
