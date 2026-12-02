package com.example.warehouse.web;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.repository.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

/**
 * Общие данные для всех страниц: текущий пользователь и его роли.
 *
 * Нужно для единого меню: пункты показываются по ролям (шаг 5).
 * Проверка прав при этом ВСЕГДА дублируется на сервере в SecurityConfig —
 * скрытие пункта меню не является защитой.
 *
 * Те же флаги используются и для кнопок: кнопка изменения показывается только той роли,
 * которой сервер разрешает соответствующее действие (см. SecurityConfig).
 */
@ControllerAdvice
public class GlobalModelAttributes {

    private final AppUserRepository appUserRepository;

    public GlobalModelAttributes(AppUserRepository appUserRepository) {
        this.appUserRepository = appUserRepository;
    }

    @ModelAttribute("requestPath")
    public String requestPath(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    @ModelAttribute("currentUser")
    public AppUser currentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return appUserRepository.findByUsername(authentication.getName()).orElse(null);
    }

    @ModelAttribute("roles")
    public List<String> roles(Authentication authentication) {
        if (authentication == null) {
            return List.of();
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(a -> a.startsWith("ROLE_") ? a.substring(5) : a)
                .toList();
    }

    @ModelAttribute("isAdmin")
    public boolean isAdmin(Authentication authentication) {
        return hasRole(authentication, "ADMIN");
    }

    @ModelAttribute("isManager")
    public boolean isManager(Authentication authentication) {
        return hasRole(authentication, "MANAGER");
    }

    @ModelAttribute("isWarehouse")
    public boolean isWarehouse(Authentication authentication) {
        return hasRole(authentication, "WAREHOUSE");
    }

    @ModelAttribute("isRepresentative")
    public boolean isRepresentative(Authentication authentication) {
        return hasRole(authentication, "REPRESENTATIVE");
    }

    /** Может работать со складом: кладовщик, менеджер, администратор. */
    @ModelAttribute("canWorkWithStock")
    public boolean canWorkWithStock(Authentication authentication) {
        return hasRole(authentication, "ADMIN") || hasRole(authentication, "MANAGER") || hasRole(authentication, "WAREHOUSE");
    }

    /** Может вести справочники каталога: менеджер или администратор. */
    @ModelAttribute("canEditCatalog")
    public boolean canEditCatalog(Authentication authentication) {
        return hasRole(authentication, "ADMIN") || hasRole(authentication, "MANAGER");
    }

    /**
     * Может менять остатки: приёмка, очистка ячейки.
     * Совпадает с правилом доступа к /stock/** и /warehouses/** в SecurityConfig.
     */
    @ModelAttribute("canChangeStock")
    public boolean canChangeStock(Authentication authentication) {
        return hasRole(authentication, "ADMIN") || hasRole(authentication, "MANAGER") || hasRole(authentication, "WAREHOUSE");
    }

    private boolean hasRole(Authentication authentication, String role) {
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}
