package com.example.warehouse.service;

import com.example.warehouse.catalog.Store;
import com.example.warehouse.catalog.repository.StoreRepository;
import com.example.warehouse.catalog.repository.OperationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Справочник магазинов.
 *
 * Архивация сохраняет магазин для истории. Физическое удаление разрешено только для
 * магазина, который ещё не использовался в операциях. Название проверяется без учёта
 * регистра среди активных и архивных записей, чтобы пользователь получил понятную ошибку.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StoreService {

    private final StoreRepository storeRepository;
    private final OperationRepository operationRepository;

    @Transactional(readOnly = true)
    public List<Store> listActive(String query) {
        if (query == null || query.isBlank()) {
            return storeRepository.findByArchivedFalseOrderByName();
        }
        return storeRepository.searchActive(query.trim());
    }

    @Transactional(readOnly = true)
    public List<Store> listArchived() {
        return storeRepository.findAllByOrderByName().stream().filter(Store::isArchived).toList();
    }

    @Transactional(readOnly = true)
    public List<Store> listAll() {
        return storeRepository.findAllByOrderByName();
    }

    @Transactional
    public Store create(String name, String address, String phone, String note) {
        String cleanName = cleanName(name);
        if (storeRepository.findByNameIgnoreCase(cleanName).isPresent()) {
            throw new IllegalArgumentException("Магазин с названием «" + cleanName + "» уже есть в списке");
        }
        Store store = new Store();
        store.setName(cleanName);
        apply(store, address, phone, note);
        store = storeRepository.save(store);
        log.info("Создан магазин {} (id {})", store.getName(), store.getId());
        return store;
    }

    @Transactional
    public Store update(Long id, String name, String address, String phone, String note) {
        Store store = storeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Магазин не найден"));
        String cleanName = cleanName(name);
        // Дубль проверяем у другого магазина: своё же название менять на «то же» можно.
        storeRepository.findByNameIgnoreCase(cleanName).ifPresent(other -> {
            if (!other.getId().equals(id)) {
                throw new IllegalArgumentException("Магазин с названием «" + cleanName + "» уже есть в списке");
            }
        });
        store.setName(cleanName);
        apply(store, address, phone, note);
        Store saved = storeRepository.save(store);
        log.info("Изменён магазин {} (id {})", saved.getName(), saved.getId());
        return saved;
    }

    @Transactional
    public Store archive(Long id) {
        Store store = storeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Магазин не найден"));
        store.setArchived(true);
        store = storeRepository.save(store);
        log.info("Магазин {} перенесён в архив (id {})", store.getName(), id);
        return store;
    }

    @Transactional
    public Store restore(Long id) {
        Store store = storeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Магазин не найден"));
        // Возврат из архива не должен создавать дубль активного названия.
        String name = store.getName();
        storeRepository.findByNameIgnoreCaseAndArchivedFalse(name).ifPresent(other -> {
            throw new IllegalArgumentException(
                    "Нельзя вернуть из архива: активный магазин с названием «" + name + "» уже есть");
        });
        store.setArchived(false);
        Store saved = storeRepository.save(store);
        log.info("Магазин {} возвращён из архива (id {})", saved.getName(), id);
        return saved;
    }

    @Transactional
    public void deleteUnused(Long id) {
        Store store = storeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Магазин не найден"));
        if (operationRepository.existsByStoreId(id)) {
            throw new IllegalArgumentException("Нельзя удалить: магазин указан в истории операций.");
        }
        storeRepository.delete(store);
        log.info("Удалён неиспользуемый магазин {} (id {})", store.getName(), id);
    }

    /** Активный магазин по id — для привязки выгрузки. */
    @Transactional(readOnly = true)
    public Store requireActive(Long id) {
        Store store = storeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Магазин не найден"));
        if (store.isArchived()) {
            throw new IllegalArgumentException("Магазин «" + store.getName() + "» в архиве");
        }
        return store;
    }

    private void apply(Store store, String address, String phone, String note) {
        store.setAddress(blankToNull(address));
        store.setPhone(blankToNull(phone));
        store.setNote(blankToNull(note));
    }

    private String cleanName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Укажите название магазина");
        }
        if (clean.length() > 255) {
            throw new IllegalArgumentException("Название длиннее 255 символов — сократите его");
        }
        return clean;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
