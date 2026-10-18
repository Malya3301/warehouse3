package com.example.warehouse.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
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
        http
                .authorizeHttpRequests(auth -> auth
                        // Публичное: статика и вход
                        .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.ico", "/login", "/error").permitAll()

                        // Только администратор
                        .requestMatchers("/admin/**", "/settings/**").hasRole("ADMIN")

                        // Отчёты и справочники каталога: руководитель и администратор
                        .requestMatchers("/reports/**").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers("/dictionaries/**").hasAnyRole("ADMIN", "MANAGER")

                        // Работа со складом: кладовщик, руководитель, администратор
                        .requestMatchers("/warehouses/**", "/stock/**", "/locations/**", "/shipments/**")
                        .hasAnyRole("ADMIN", "MANAGER", "WAREHOUSE")

                        // Сканер и поиск по коду: нужен и представителю (свои образцы), и первому этажу
                        .requestMatchers("/scan", "/api/scan/**").hasAnyRole("ADMIN", "MANAGER", "WAREHOUSE", "REPRESENTATIVE")

                        // Просмотр карточек и картинок штрихкодов — всем, кто вошёл
                        // (в том числе представителю: ему нужны этикетки и остатки по своим образцам)
                        .requestMatchers("/barcode/**", "/variants/**", "/").authenticated()

                        // Всё остальное — только после входа
                        .anyRequest().authenticated()
                )
                .userDetailsService(userDetailsService) // пользователи берутся из БД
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
