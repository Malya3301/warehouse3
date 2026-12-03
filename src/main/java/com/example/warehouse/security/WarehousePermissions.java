package com.example.warehouse.security;

import com.example.warehouse.catalog.Location;
import org.springframework.security.core.Authentication;

public final class WarehousePermissions {
    static final String[] CATALOG_ROLES = {"ADMIN", "MANAGER"};
    static final String[] STOCK_ROLES = {"ADMIN", "MANAGER", "WAREHOUSE"};
    static final String[] SCANNER_ROLES = {"ADMIN", "MANAGER", "WAREHOUSE", "REPRESENTATIVE"};

    private WarehousePermissions() { }

    public static boolean canWorkWithStock(Authentication authentication) {
        return hasAnyRole(authentication, STOCK_ROLES);
    }

    public static boolean canEditCatalog(Authentication authentication) {
        return hasAnyRole(authentication, CATALOG_ROLES);
    }

    public static String representativeUsername(Authentication authentication) {
        return hasAnyRole(authentication, "REPRESENTATIVE") && !canWorkWithStock(authentication)
                ? authentication.getName() : null;
    }

    public static boolean isAssignedSuitcase(Location location, String username) {
        return username != null && !location.isArchived() && "SUITCASE".equals(location.getType())
                && location.getResponsibleUser() != null
                && username.equals(location.getResponsibleUser().getUsername());
    }

    private static boolean hasAnyRole(Authentication authentication, String... roles) {
        if (authentication == null) return false;
        for (String role : roles) {
            if (authentication.getAuthorities().stream().anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()))) {
                return true;
            }
        }
        return false;
    }
}
