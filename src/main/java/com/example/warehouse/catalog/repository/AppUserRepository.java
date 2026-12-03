package com.example.warehouse.catalog.repository;

import com.example.warehouse.catalog.AppUser;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsername(String username);
    boolean existsByUsername(String username);
    boolean existsByIdAndVersionAndActiveTrue(Long id, long version);
    List<AppUser> findAllByOrderByUsernameAsc();
    List<AppUser> findByActiveTrue();
    List<AppUser> findByRoleAndActiveTrueOrderByFullNameAscUsernameAsc(String role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.role = 'ADMIN' and u.active = true order by u.id")
    List<AppUser> lockActiveAdmins();
}
