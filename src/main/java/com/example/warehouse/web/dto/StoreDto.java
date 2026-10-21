package com.example.warehouse.web.dto;

import com.example.warehouse.catalog.Store;

/**
 * Магазин для окна справочника. Отдаём только то, что нужно странице:
 * никаких ленивых связей (см. AGENTS.md про LazyInitializationException).
 */
public record StoreDto(Long id, String name, String address, String phone, String note, boolean archived) {

    public static StoreDto of(Store store) {
        return new StoreDto(store.getId(), store.getName(), store.getAddress(),
                store.getPhone(), store.getNote(), store.isArchived());
    }
}
