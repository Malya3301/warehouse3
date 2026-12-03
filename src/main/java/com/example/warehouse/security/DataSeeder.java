package com.example.warehouse.security;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.repository.AppUserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

/**
 * Создаёт стартовых пользователей, если их ещё нет.
 *
 * Пароли задаются переменными окружения (для разработки есть значения по умолчанию):
 *   APP_ADMIN_PASSWORD, APP_MANAGER_PASSWORD, APP_WAREHOUSE_PASSWORD, APP_REPRESENTATIVE_PASSWORD
 * На бою значения по умолчанию нужно переопределить — в репозитории боевых паролей нет.
 *
 * В профиле prod (application-prod.properties) значений по умолчанию НЕТ:
 * без APP_ADMIN_PASSWORD приложение не стартует — это защита от входа admin/admin на сервере.
 * Там же пароль администратора доводится до значения переменной окружения, если он изменился
 * (проще всего менять пароль так: новый APP_ADMIN_PASSWORD + перезапуск контейнера).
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
    public void run(String... args) {
        boolean prod = environment.matchesProfiles("prod");

        // На бою не должно быть входа admin/admin: без пароля из окружения не стартуем вовсе.
        if (prod && (adminPassword == null || adminPassword.isBlank())) {
            throw new IllegalStateException(
                    "Не задан пароль администратора. Укажите переменную окружения APP_ADMIN_PASSWORD "
                            + "(файл .env рядом с docker-compose.yml) и перезапустите приложение.");
        }

        createUserIfNotFound("admin", adminPassword, "ADMIN", "Администратор");
        createUserIfNotFound("manager", managerPassword, "MANAGER", "Руководитель");
        createUserIfNotFound("warehouse", warehousePassword, "WAREHOUSE", "Кладовщик");
        createUserIfNotFound("rep", representativePassword, "REPRESENTATIVE", "Представитель");
    }

    private void createUserIfNotFound(String username, String password, String role, String fullName) {
        var existing = userRepository.findByUsername(username);
        if (publicAccess) {
            boolean usesDefault = password == null || password.isBlank()
                    ? existing.filter(AppUser::isActive)
                            .map(user -> passwordEncoder.matches(username, user.getPassword())).orElse(false)
                    : username.equals(password);
            if (usesDefault) {
                throw new IllegalStateException("Для публичного доступа задайте в .env новый пароль для " + username + ".");
            }
        }
        if (existing.isPresent()) {
            syncPasswordInProd(existing.get(), username, password);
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

    /**
     * В prod пароль существующего пользователя приводится к значению переменной окружения,
     * если оно задано и отличается. Так «смена пароля администратора = новый APP_ADMIN_PASSWORD
     * + перезапуск» работает без отдельной страницы настроек.
     * В разработке пароль из БД не перезаписывается.
     */
    private void syncPasswordInProd(AppUser user, String username, String password) {
        if (!environment.matchesProfiles("prod") || password == null || password.isBlank()) {
            return;
        }
        if (passwordEncoder.matches(password, user.getPassword())) {
            return;
        }
        user.setPassword(passwordEncoder.encode(password));
        userRepository.save(user);
        log.info("Пароль пользователя {} обновлён из переменной окружения", username);
    }
}
