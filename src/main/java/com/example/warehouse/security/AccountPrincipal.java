package com.example.warehouse.security;

import com.example.warehouse.catalog.AppUser;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

final class AccountPrincipal extends User {
    private final long accountId;
    private final long version;

    AccountPrincipal(AppUser account) {
        super(account.getUsername(), account.getPassword(), account.isActive(), true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_" + account.getRole())));
        accountId = account.getId();
        version = account.getVersion();
    }

    long accountId() {
        return accountId;
    }

    long version() {
        return version;
    }
}
