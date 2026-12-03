package com.example.warehouse.service;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.repository.AppUserRepository;
import com.example.warehouse.security.AccountPasswords;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class UserAdministration {
    private static final Pattern USERNAME = Pattern.compile("[\\p{L}\\p{N}._-]{1,50}");
    private final AppUserRepository users;
    private final PasswordEncoder passwords;

    public enum Role {
        ADMIN("Администратор"), MANAGER("Руководитель"), WAREHOUSE("Кладовщик"),
        REPRESENTATIVE("Представитель");

        private final String label;

        Role(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public record Summary(Long id, String username, String fullName, String role, String roleLabel,
                          boolean active, long version) { }

    @Transactional(readOnly = true)
    public List<Summary> list() {
        return users.findAllByOrderByUsernameAsc().stream().map(this::summary).toList();
    }

    @Transactional(readOnly = true)
    public Summary find(Long id) {
        return users.findById(id).map(this::summary).orElse(null);
    }

    @Transactional
    public void create(String actor, String login, String role, String password) {
        lockAdminsAndCheckActor(actor);
        String username = validatedUsername(login);
        Role newRole = validatedRole(role);
        validateAvailable(username);
        validatePassword(username, password);

        AppUser user = new AppUser();
        user.setUsername(username);
        user.setRole(newRole.name());
        user.setPassword(passwords.encode(password));
        users.save(user);
    }

    @Transactional
    public void update(String actor, Long id, long version, String login, String role, String password) {
        List<AppUser> admins = lockAdminsAndCheckActor(actor);
        AppUser user = loadForEdit(id, version);
        String username = user.getUsername().equals(login) ? user.getUsername() : validatedUsername(login);
        Role newRole = validatedRole(role);
        protectLastAdmin(admins, user, newRole == Role.ADMIN && user.isActive());

        if (!username.equals(user.getUsername())) {
            validateAvailable(username);
        }
        if (password != null && !password.isEmpty()) {
            validatePassword(username, password);
            user.setPassword(passwords.encode(password));
        }
        user.setUsername(username);
        user.setRole(newRole.name());
    }

    @Transactional
    public void setActive(String actor, Long id, long version, boolean active) {
        List<AppUser> admins = lockAdminsAndCheckActor(actor);
        AppUser user = loadForEdit(id, version);
        protectLastAdmin(admins, user, active && Role.ADMIN.name().equals(user.getRole()));
        if (active && !user.isActive() && AccountPasswords.matchesDevelopmentPassword(passwords, user.getPassword())) {
            throw new IllegalArgumentException("Задайте новый пароль перед включением этого аккаунта.");
        }
        user.setActive(active);
    }

    private List<AppUser> lockAdminsAndCheckActor(String actor) {
        List<AppUser> admins = users.lockActiveAdmins();
        if (admins.stream().noneMatch(user -> user.getUsername().equals(actor))) {
            throw new AccessDeniedException("Доступ к управлению пользователями закрыт.");
        }
        return admins;
    }

    private AppUser loadForEdit(Long id, long version) {
        AppUser user = users.findById(id).orElseThrow(() -> new IllegalArgumentException("Пользователь не найден."));
        if (user.getVersion() != version) {
            throw new IllegalArgumentException("Аккаунт уже изменился. Откройте карточку заново.");
        }
        return user;
    }

    private void protectLastAdmin(List<AppUser> admins, AppUser user, boolean remainsAdmin) {
        if (!remainsAdmin && admins.size() == 1 && admins.get(0).getId().equals(user.getId())) {
            throw new IllegalArgumentException("В системе должен остаться хотя бы один активный администратор.");
        }
    }

    private String validatedUsername(String login) {
        String username = login == null ? "" : login.strip();
        if (!USERNAME.matcher(username).matches()) {
            throw new IllegalArgumentException("Логин должен содержать от 1 до 50 букв, цифр или знаков . _ -");
        }
        return username;
    }

    private void validateAvailable(String username) {
        if (users.existsByUsername(username)) {
            throw new IllegalArgumentException("Этот логин уже занят.");
        }
    }

    private Role validatedRole(String role) {
        for (Role candidate : Role.values()) {
            if (candidate.name().equals(role)) return candidate;
        }
        throw new IllegalArgumentException("Выберите роль из списка.");
    }

    private void validatePassword(String username, String password) {
        if (password == null || password.isBlank() || password.codePointCount(0, password.length()) < 8) {
            throw new IllegalArgumentException("Пароль должен содержать не менее 8 символов.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Пароль слишком длинный. Укажите более короткий.");
        }
        if (password.equalsIgnoreCase(username) || AccountPasswords.isDevelopmentPassword(password)) {
            throw new IllegalArgumentException("Придумайте пароль, отличный от логина и паролей разработки.");
        }
    }

    private Summary summary(AppUser user) {
        String label = user.getRole();
        for (Role role : Role.values()) {
            if (role.name().equals(user.getRole())) label = role.getLabel();
        }
        return new Summary(user.getId(), user.getUsername(), user.getFullName(), user.getRole(),
                label, user.isActive(), user.getVersion());
    }
}
