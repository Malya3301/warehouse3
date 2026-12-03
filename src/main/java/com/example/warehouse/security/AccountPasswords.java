package com.example.warehouse.security;

import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Set;

public final class AccountPasswords {
    private static final Set<String> DEVELOPMENT_PASSWORDS = Set.of("admin", "manager", "warehouse", "rep");

    private AccountPasswords() { }

    public static boolean isDevelopmentPassword(String password) {
        return DEVELOPMENT_PASSWORDS.contains(password);
    }

    public static boolean matchesDevelopmentPassword(PasswordEncoder encoder, String hash) {
        return DEVELOPMENT_PASSWORDS.stream().anyMatch(password -> encoder.matches(password, hash));
    }
}
