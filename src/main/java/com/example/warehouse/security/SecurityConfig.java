package com.example.warehouse.security;

import com.example.warehouse.catalog.repository.AppUserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import lombok.RequiredArgsConstructor;

import static com.example.warehouse.security.WarehousePermissions.CATALOG_ROLES;
import static com.example.warehouse.security.WarehousePermissions.SCANNER_ROLES;
import static com.example.warehouse.security.WarehousePermissions.STOCK_ROLES;

/**
 * Правила доступа по ролям.
 *
 * Важно: пути контроллеров не совпадают с шаблонами вида /admin/** или /warehouse/**,
 * поэтому правила заданы по РЕАЛЬНЫМ путям (/dictionaries/**, /warehouses/**, /stock/** и т. д.).
 * Скрытие пунктов меню — только удобство: настоящая проверка прав здесь.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService userDetailsService;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, AppUserRepository users) throws Exception {
        AccessDeniedHandler friendlyDeniedHandler = (request, response, exception) -> {
            response.setStatus(403);
            if ("POST".equalsIgnoreCase(request.getMethod())
                    && "/stock/receive".equals(request.getRequestURI())) {
                request.setAttribute("receiveCsrfError", true);
            }
            request.getRequestDispatcher("/error/403").forward(request, response);
        };
        http
                .authorizeHttpRequests(auth -> auth
                        // Публичное: статика и вход
                        .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.ico", "/login", "/error", "/error/**").permitAll()

                        // Только администратор
                        .requestMatchers("/admin/**", "/settings/**").hasRole("ADMIN")

                        // Отчёты и справочники каталога: руководитель и администратор
                        .requestMatchers("/reports/**", "/dictionaries/**").hasAnyRole(CATALOG_ROLES)
                        .requestMatchers(HttpMethod.POST, "/warehouses/*/racks", "/warehouses/*/cells/*/clear",
                                "/locations/*/archive", "/locations/*/responsible").hasAnyRole(CATALOG_ROLES)
                        .requestMatchers("/locations/suitcases").hasAnyRole(CATALOG_ROLES)

                        // Быстрое добавление магазина из выгрузки: кладовщик тоже может
                        // завести новый магазин прямо в момент отгрузки, не уходя из системы.
                        // Полный справочник магазинов (/dictionaries/stores/**) остаётся
                        // за ADMIN/MANAGER — правило выше его уже покрывает.
                        .requestMatchers("/api/stores").hasAnyRole(STOCK_ROLES)

                        // Карточка чемодана дополнительно проверяет владельца.
                        .requestMatchers("/locations/my-suitcases").hasRole("REPRESENTATIVE")
                        .requestMatchers("/locations/{id:[0-9]+}").hasAnyRole(SCANNER_ROLES)

                        // Работа со складом: кладовщик, руководитель, администратор
                        .requestMatchers("/warehouses/**", "/stock/**", "/locations/**", "/shipments/**")
                        .hasAnyRole(STOCK_ROLES)

                        // Сканер и поиск по коду: нужен и представителю (свои образцы), и первому этажу
                        .requestMatchers("/scan", "/api/scan/**").hasAnyRole(SCANNER_ROLES)

                        // Правка каталога вариантов: только руководитель и администратор.
                        // Правила стоят выше общего /variants/** и закрывают прямые запросы,
                        // даже если страница карточки остаётся видимой всем вошедшим.
                        .requestMatchers("/variants/*/edit-data", "/variants/*/edit-preview", "/variants/*/edit", "/variants/*/history")
                        .hasAnyRole(CATALOG_ROLES)

                        // Просмотр карточек и картинок штрихкодов — всем, кто вошёл
                        // (в том числе представителю: ему нужны этикетки и остатки по своим образцам)
                        .requestMatchers("/barcode/**", "/variants/**", "/").hasAnyRole(SCANNER_ROLES)

                        // Всё остальное — только после входа
                        .anyRequest().authenticated()
                )
                .addFilterBefore(new AccountSessionFilter(users), AuthorizationFilter.class)
                .userDetailsService(userDetailsService)
                .exceptionHandling(errors -> errors.accessDeniedHandler(friendlyDeniedHandler))
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/", true)
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                );

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
