package com.example.warehouse.security;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.repository.AppUserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

/**
 * Создаёт стартовые аккаунты в пустой базе. После настройки доступами управляет администратор.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataSeeder implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    @Value("${app.seed.admin-password:admin}")
    private String adminPassword;

    @Value("${app.seed.manager-password:manager}")
    private String managerPassword;

    @Value("${app.seed.warehouse-password:warehouse}")
    private String warehousePassword;

    @Value("${app.seed.representative-password:rep}")
    private String representativePassword;

    @Value("${WAREHOUSE_PUBLIC_ACCESS:false}")
    private boolean publicAccess;

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() == 0) {
            if (environment.matchesProfiles("prod") && (adminPassword == null || adminPassword.isBlank())) {
                throw new IllegalStateException(
                        "Для первого запуска задайте пароль администратора APP_ADMIN_PASSWORD в файле .env.");
            }
            createUser("admin", adminPassword, "ADMIN", "Администратор");
            createUser("manager", managerPassword, "MANAGER", "Руководитель");
            createUser("warehouse", warehousePassword, "WAREHOUSE", "Кладовщик");
            createUser("rep", representativePassword, "REPRESENTATIVE", "Представитель");
        }
        if (publicAccess) {
            for (AppUser user : userRepository.findByActiveTrue()) {
                if (AccountPasswords.matchesDevelopmentPassword(passwordEncoder, user.getPassword())) {
                    throw new IllegalStateException(
                            "Для публичного доступа смените пароль разработки у аккаунта " + user.getUsername()
                                    + ". Для первого запуска задайте новый пароль в .env. Для существующей базы "
                                    + "запустите приложение локально и смените пароль в разделе «Пользователи».");
                }
            }
        }
    }

    private void createUser(String username, String password, String role, String fullName) {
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
