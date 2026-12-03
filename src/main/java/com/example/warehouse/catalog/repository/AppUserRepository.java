package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsername(String username);
    List<AppUser> findByRoleAndActiveTrueOrderByFullNameAscUsernameAsc(String role);
}
