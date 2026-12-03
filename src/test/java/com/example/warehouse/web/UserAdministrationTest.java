package com.example.warehouse.web;

import com.example.warehouse.catalog.repository.AppUserRepository;
import com.example.warehouse.security.DataSeeder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserAdministrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private AppUserRepository users;
    @Autowired private DataSeeder seeder;

    @Test
    void nonAdminCannotOpenFormsOrSaveEvenWithCsrf() throws Exception {
        mvc.perform(get("/admin/users").with(user("manager").roles("MANAGER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/users/new").with(user("manager").roles("MANAGER")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/save").with(user("warehouse").roles("WAREHOUSE")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/1/status").with(user("rep").roles("REPRESENTATIVE")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/save").with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateRenameChangeRoleAndPasswordThenDisableAndEnableAccount() throws Exception {
        mvc.perform(get("/admin/users/new").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Новый пользователь")));
        create("employee-crud", "MANAGER", "first-password");
        var account = users.findByUsername("employee-crud").orElseThrow();
        assertThat(account.getPassword()).isNotEqualTo("first-password");
        var initialSession = signIn("employee-crud", "first-password");

        mvc.perform(post("/admin/users/save").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("id", account.getId().toString()).param("version", Long.toString(account.getVersion()))
                        .param("username", "employee-renamed").param("role", "WAREHOUSE").param("password", "second-password"))
                .andExpect(redirectedUrl("/admin/users"));
        mvc.perform(get("/dictionaries").session(initialSession))
                .andExpect(redirectedUrl("/login?accountChanged"));
        mvc.perform(formLogin().user("employee-crud").password("first-password"))
                .andExpect(redirectedUrl("/login?error"));
        mvc.perform(formLogin().user("employee-renamed").password("first-password"))
                .andExpect(redirectedUrl("/login?error"));
        var renamedSession = signIn("employee-renamed", "second-password");
        mvc.perform(get("/dictionaries").session(renamedSession)).andExpect(status().isForbidden());
        var renamed = users.findByUsername("employee-renamed").orElseThrow();
        assertThat(renamed.getId()).isEqualTo(account.getId());

        setActive(renamed.getId(), renamed.getVersion(), false);
        mvc.perform(get("/stock/receive").session(renamedSession))
                .andExpect(redirectedUrl("/login?accountChanged"));
        mvc.perform(formLogin().user("employee-renamed").password("second-password"))
                .andExpect(redirectedUrl("/login?error"));
        var disabled = users.findByUsername("employee-renamed").orElseThrow();
        setActive(disabled.getId(), disabled.getVersion(), true);
        mvc.perform(get("/stock/receive").session(signIn("employee-renamed", "second-password")))
                .andExpect(status().isOk());
    }

    @Test
    void duplicateLoginAndWeakPasswordRenderUsefulErrorsWithoutReturningPassword() throws Exception {
        mvc.perform(post("/admin/users/save").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("username", "admin").param("role", "ADMIN").param("password", "private-password"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Этот логин уже занят")))
                .andExpect(content().string(not(containsString("private-password"))));
        mvc.perform(post("/admin/users/save").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("username", "short-password-user").param("role", "ADMIN").param("password", "short"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("не менее 8 символов")));
        assertThat(users.findByUsername("short-password-user")).isEmpty();
    }

    @Test
    void lastAdministratorCannotBeDisabledOrDemotedAndSeederPreservesRename() throws Exception {
        var admin = users.findByUsername("admin").orElseThrow();
        String version = Long.toString(admin.getVersion());
        mvc.perform(post("/admin/users/{id}/status", admin.getId()).with(user("admin").roles("ADMIN")).with(csrf())
                        .param("version", version).param("active", "false"))
                .andExpect(redirectedUrl("/admin/users"))
                .andExpect(flash().attribute("error", containsString("активный администратор")));
        mvc.perform(post("/admin/users/save").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("id", admin.getId().toString()).param("version", version)
                        .param("username", "admin").param("role", "MANAGER").param("password", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("активный администратор")));
        mvc.perform(post("/admin/users/save").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("id", admin.getId().toString()).param("version", version)
                        .param("username", "renamed-admin").param("role", "ADMIN").param("password", "new-admin-password"))
                .andExpect(redirectedUrl("/admin/users"));
        seeder.run();
        assertThat(users.findByUsername("admin")).isEmpty();
        signIn("renamed-admin", "new-admin-password");
    }

    private void create(String username, String role, String password) throws Exception {
        mvc.perform(post("/admin/users/save").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("username", username).param("role", role).param("password", password))
                .andExpect(redirectedUrl("/admin/users"));
    }

    private MockHttpSession signIn(String username, String password) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin().user(username).password(password))
                .andExpect(redirectedUrl("/")).andReturn().getRequest().getSession(false);
    }

    private void setActive(Long id, long version, boolean active) throws Exception {
        mvc.perform(post("/admin/users/{id}/status", id).with(user("admin").roles("ADMIN")).with(csrf())
                        .param("version", Long.toString(version)).param("active", Boolean.toString(active)))
                .andExpect(redirectedUrl("/admin/users")).andExpect(flash().attributeExists("success"));
    }
}
