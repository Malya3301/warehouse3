package com.example.warehouse.service;

import com.example.warehouse.catalog.Store;
import com.example.warehouse.catalog.repository.StoreRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты справочника магазинов (задача А, п. 4):
 * создание, дубль без учёта регистра, изменение, архивация,
 * возврат из архива, проверка requireActive.
 */
@SpringBootTest
@Transactional
class StoreServiceTest {

    @Autowired
    private StoreService storeService;

    @Autowired
    private StoreRepository storeRepository;

    @Test
    void createStoreSuccess() {
        String name = "Оптика " + UUID.randomUUID();
        Store store = storeService.create(name, "ул. Ленина, 10", "+7 999 000-00-00", "Заметка");

        assertNotNull(store.getId());
        assertEquals(name, store.getName());
        assertEquals("ул. Ленина, 10", store.getAddress());
        assertEquals("+7 999 000-00-00", store.getPhone());
        assertEquals("Заметка", store.getNote());
        assertFalse(store.isArchived());
        assertNotNull(store.getCreatedAt());
    }

    @Test
    void duplicateNameCaseInsensitiveRejected() {
        String base = "Люкс Оптика " + UUID.randomUUID().toString().substring(0, 6);
        storeService.create(base.toLowerCase(), "Адрес 1", null, null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                storeService.create(base.toUpperCase(), "Адрес 2", null, null));
        assertTrue(ex.getMessage().contains("уже есть в списке"));
    }

    @Test
    void emptyNameRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                storeService.create("   ", null, null, null));
    }

    @Test
    void archiveAndRestore() {
        String name = "Архивный Тест " + UUID.randomUUID().toString().substring(0, 6);
        Store store = storeService.create(name, "Адрес", null, null);
        Long id = store.getId();

        // Архивация
        Store archived = storeService.archive(id);
        assertTrue(archived.isArchived());

        // В активных не виден
        List<Store> active = storeService.listActive(name);
        assertTrue(active.isEmpty());

        // requireActive отклоняет архивный
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                storeService.requireActive(id));
        assertTrue(ex.getMessage().contains("в архиве"));

        // Возврат из архива
        Store restored = storeService.restore(id);
        assertFalse(restored.isArchived());
        assertEquals(1, storeService.listActive(name).size());
        assertNotNull(storeService.requireActive(id));
    }

    @Test
    void cannotRestoreIfActiveDuplicateExists() {
        String name = "Дублируемый " + UUID.randomUUID().toString().substring(0, 6);
        Store first = storeService.create(name, null, null, null);
        storeService.archive(first.getId());

        // Заводим новый активный с тем же именем (в архиве имя освободилось)
        storeService.create(name, "Новый адрес", null, null);

        // Попытка вернуть старый должна отбиться
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                storeService.restore(first.getId()));
        assertTrue(ex.getMessage().contains("уже есть"));
    }
}
