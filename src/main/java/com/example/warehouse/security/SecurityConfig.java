package com.example.warehouse.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import lombok.RequiredArgsConstructor;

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
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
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
                        .requestMatchers("/reports/**").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers("/dictionaries/**").hasAnyRole("ADMIN", "MANAGER")

                        // Быстрое добавление магазина из выгрузки: кладовщик тоже может
                        // завести новый магазин прямо в момент отгрузки, не уходя из системы.
                        // Полный справочник магазинов (/dictionaries/stores/**) остаётся
                        // за ADMIN/MANAGER — правило выше его уже покрывает.
                        .requestMatchers("/api/stores").hasAnyRole("ADMIN", "MANAGER", "WAREHOUSE")

                        // Инвентаризация: создание и подсчёт доступны складским ролям.
                        .requestMatchers("/inventory/*/post", "/inventory/*/return-to-counting")
                        .hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers("/inventory/**").hasAnyRole("ADMIN", "MANAGER", "WAREHOUSE")

                        // Работа со складом: кладовщик, руководитель, администратор
                        .requestMatchers("/warehouses/**", "/stock/**", "/locations/**", "/shipments/**")
                        .hasAnyRole("ADMIN", "MANAGER", "WAREHOUSE")

                        // Сканер и поиск по коду: нужен и представителю (свои образцы), и первому этажу
                        .requestMatchers("/scan", "/api/scan/**").hasAnyRole("ADMIN", "MANAGER", "WAREHOUSE", "REPRESENTATIVE")

                        // Правка каталога вариантов: только руководитель и администратор.
                        // Правила стоят выше общего /variants/** и закрывают прямые запросы,
                        // даже если страница карточки остаётся видимой всем вошедшим.
                        .requestMatchers("/variants/*/edit-data", "/variants/*/edit-preview", "/variants/*/edit", "/variants/*/history")
                        .hasAnyRole("ADMIN", "MANAGER")

                        // Просмотр карточек и картинок штрихкодов — всем, кто вошёл
                        // (в том числе представителю: ему нужны этикетки и остатки по своим образцам)
                        .requestMatchers("/barcode/**", "/variants/**", "/").authenticated()

                        // Всё остальное — только после входа
                        .anyRequest().authenticated()
                )
                .userDetailsService(userDetailsService) // пользователи берутся из БД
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
