package com.example.warehouse.security;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.repository.AppUserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

/**
 * Создаёт стартовых пользователей, если их ещё нет.
 *
 * Пароли задаются переменными окружения (для разработки есть значения по умолчанию):
 *   APP_ADMIN_PASSWORD, APP_MANAGER_PASSWORD, APP_WAREHOUSE_PASSWORD, APP_REP_PASSWORD
 * На бою значения по умолчанию нужно переопределить — в репозитории боевых паролей нет.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataSeeder implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.seed.admin-password:admin}")
    private String adminPassword;

    @Value("${app.seed.manager-password:manager}")
    private String managerPassword;

    @Value("${app.seed.warehouse-password:warehouse}")
    private String warehousePassword;

    @Value("${app.seed.representative-password:rep}")
    private String representativePassword;

    @Override
    public void run(String... args) {
        createUserIfNotFound("admin", adminPassword, "ADMIN", "Администратор");
        createUserIfNotFound("manager", managerPassword, "MANAGER", "Руководитель");
        createUserIfNotFound("warehouse", warehousePassword, "WAREHOUSE", "Кладовщик");
        createUserIfNotFound("rep", representativePassword, "REPRESENTATIVE", "Представитель");
    }

    private void createUserIfNotFound(String username, String password, String role, String fullName) {
        if (userRepository.findByUsername(username).isPresent()) {
            return;
        }
        if (password == null || password.isBlank()) {
            log.warn("Пользователь {} не создан: пароль не задан (пустая переменная окружения)", username);
            return;
        }
        AppUser user = new AppUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(password));
        user.setRole(role);
        user.setFullName(fullName);
        userRepository.save(user);
        log.info("Создан пользователь {} с ролью {}", username, role);
    }
}
