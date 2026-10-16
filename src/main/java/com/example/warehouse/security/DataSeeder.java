package com.example.warehouse.security;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.repository.AppUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        createUserIfNotFound("admin", "admin", "ADMIN", "Администратор");
        createUserIfNotFound("manager", "manager", "MANAGER", "Руководитель");
        createUserIfNotFound("warehouse", "warehouse", "WAREHOUSE", "Кладовщик");
        createUserIfNotFound("rep", "rep", "REPRESENTATIVE", "Представитель");
    }

    private void createUserIfNotFound(String username, String password, String role, String fullName) {
        if (userRepository.findByUsername(username).isEmpty()) {
            AppUser user = new AppUser();
            user.setUsername(username);
            user.setPassword(passwordEncoder.encode(password));
            user.setRole(role);
            user.setFullName(fullName);
            userRepository.save(user);
        }
    }
}