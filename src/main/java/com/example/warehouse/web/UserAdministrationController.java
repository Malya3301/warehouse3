package com.example.warehouse.web;

import com.example.warehouse.service.UserAdministration;
import com.example.warehouse.web.dto.Breadcrumb;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.util.List;

@Controller
@RequestMapping("/admin/users")
@RequiredArgsConstructor
public class UserAdministrationController {
    private static final String LIST = "redirect:/admin/users";
    private final UserAdministration users;

    @GetMapping
    public String list(ModelMap model) {
        model.addAttribute("users", users.list());
        model.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"), Breadcrumb.current("Пользователи")));
        return "admin/users/list";
    }

    @GetMapping("/new")
    public String createForm(ModelMap model) {
        return form(model, null, null, "", UserAdministration.Role.WAREHOUSE.name());
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, ModelMap model) {
        UserAdministration.Summary account = users.find(id);
        if (account == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Пользователь не найден.");
        }
        return form(model, id, account.version(), account.username(), account.role());
    }

    @PostMapping("/save")
    public String save(@RequestParam(required = false) Long id, @RequestParam(required = false) Long version,
                       @RequestParam String username, @RequestParam String role, @RequestParam String password,
                       Principal actor, ModelMap model, RedirectAttributes redirect) {
        try {
            if (id == null) {
                users.create(actor.getName(), username, role, password);
                redirect.addFlashAttribute("success", "Пользователь создан.");
            } else {
                if (version == null) throw new IllegalArgumentException("Откройте карточку пользователя заново.");
                users.update(actor.getName(), id, version, username, role, password);
                redirect.addFlashAttribute("success", "Изменения сохранены.");
            }
            return LIST;
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
        } catch (OptimisticLockingFailureException ex) {
            model.addAttribute("error", "Аккаунт уже изменился. Откройте карточку заново.");
        }
        return form(model, id, version, username, role);
    }

    @PostMapping("/{id}/status")
    public String setStatus(@PathVariable Long id, @RequestParam long version, @RequestParam boolean active,
                            Principal actor, RedirectAttributes redirect) {
        try {
            users.setActive(actor.getName(), id, version, active);
            redirect.addFlashAttribute("success", active ? "Доступ включён." : "Доступ отключён.");
        } catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        } catch (OptimisticLockingFailureException ex) {
            redirect.addFlashAttribute("error", "Аккаунт уже изменился. Повторите действие из обновлённого списка.");
        }
        return LIST;
    }

    private String form(ModelMap model, Long id, Long version, String username, String role) {
        String title = id == null ? "Новый пользователь" : "Редактирование пользователя";
        model.addAttribute("pageTitle", title);
        model.addAttribute("accountId", id);
        model.addAttribute("accountVersion", version);
        model.addAttribute("username", username);
        model.addAttribute("accountRole", role);
        model.addAttribute("accountRoles", UserAdministration.Role.values());
        model.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/admin/users", "Пользователи"), Breadcrumb.current(title)));
        return "admin/users/form";
    }
}
