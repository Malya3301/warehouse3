package com.example.warehouse.web;

import com.example.warehouse.catalog.Store;
import com.example.warehouse.service.StoreService;
import com.example.warehouse.web.dto.StoreDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * JSON-API магазинов: список, добавление, изменение, архивация, возврат из архива.
 * Работает без перезагрузки страницы (окно справочника и «+ Новый магазин» в выгрузке).
 *
 * Права по путям (SecurityConfig):
 *   /dictionaries/stores/** — ADMIN, MANAGER (полный справочник, как и остальные справочники);
 *   /api/stores             — ADMIN, MANAGER и WAREHOUSE (быстрое добавление из выгрузки).
 * Представитель доступа не имеет: справочники и выгрузка ему закрыты.
 *
 * Все изменения — POST с CSRF (Spring Security), ответ JSON с понятным сообщением об ошибке.
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class StoreApiController {

    private final StoreService storeService;

    /**
     * Список магазинов для страницы справочника: активные или архив, плюс поиск по тексту.
     * Путь /list выбран потому, что /dictionaries/stores — это сама страница справочника.
     */
    @GetMapping("/dictionaries/stores/list")
    public List<StoreDto> list(@RequestParam(required = false) String q,
                               @RequestParam(defaultValue = "0") String archived) {
        boolean showArchived = "1".equals(archived) || "true".equalsIgnoreCase(archived);
        List<Store> stores = showArchived ? storeService.listAll() : storeService.listActive(q);
        if (showArchived) {
            // При включённом переключателе ищем среди активных и архивных магазинов.
            String needle = q == null ? "" : q.trim().toLowerCase();
            if (!needle.isEmpty()) {
                stores = stores.stream()
                        .filter(s -> contains(s.getName(), needle) || contains(s.getAddress(), needle)
                                || contains(s.getPhone(), needle) || contains(s.getNote(), needle))
                        .toList();
            }
        }
        return stores.stream().map(StoreDto::of).toList();
    }

    /** Добавление магазина. Дубль названия среди всех записей — понятная ошибка, а не 500. */
    @PostMapping("/dictionaries/stores")
    public ResponseEntity<?> create(@RequestParam String name,
                                    @RequestParam(required = false) String address,
                                    @RequestParam(required = false) String phone,
                                    @RequestParam(required = false) String note) {
        return respond(() -> StoreDto.of(storeService.create(name, address, phone, note)));
    }

    /** Изменение магазина. */
    @PostMapping("/dictionaries/stores/{id}")
    public ResponseEntity<?> update(@PathVariable Long id,
                                    @RequestParam String name,
                                    @RequestParam(required = false) String address,
                                    @RequestParam(required = false) String phone,
                                    @RequestParam(required = false) String note) {
        return respond(() -> StoreDto.of(storeService.update(id, name, address, phone, note)));
    }

    /** Архивация (физического удаления нет). */
    @PostMapping("/dictionaries/stores/{id}/archive")
    public ResponseEntity<?> archive(@PathVariable Long id) {
        return respond(() -> StoreDto.of(storeService.archive(id)));
    }

    /** Возврат из архива. */
    @PostMapping("/dictionaries/stores/{id}/restore")
    public ResponseEntity<?> restore(@PathVariable Long id) {
        return respond(() -> StoreDto.of(storeService.restore(id)));
    }

    @PostMapping("/dictionaries/stores/{id}/delete")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        return respond(() -> {
            storeService.deleteUnused(id);
            return Boolean.TRUE;
        });
    }

    /**
     * Быстрое добавление магазина из выгрузки: доступно и кладовщику.
     * Ответ тот же, что у справочника, — страница выгрузки сама добавит его в список «Кому».
     */
    @PostMapping("/api/stores")
    public ResponseEntity<?> quickCreate(@RequestParam String name,
                                         @RequestParam(required = false) String address,
                                         @RequestParam(required = false) String phone,
                                         @RequestParam(required = false) String note) {
        return respond(() -> StoreDto.of(storeService.create(name, address, phone, note)));
    }

    /** Список активных магазинов — для выпадающего списка «Кому» на странице выгрузки. */
    @GetMapping("/api/stores")
    public List<StoreDto> quickList(@RequestParam(required = false) String q) {
        return storeService.listActive(q).stream().map(StoreDto::of).toList();
    }

    /**
     * Ошибки (пустое название, дубль, магазин в архиве) отдаём как JSON-сообщение,
     * чтобы окно показало понятный текст и не потеряло введённые данные.
     */
    private ResponseEntity<?> respond(java.util.function.Supplier<Object> action) {
        try {
            return ResponseEntity.ok(Map.of("ok", true, "store", action.get()));
        } catch (IllegalArgumentException e) {
            log.warn("Магазин не сохранён: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase().contains(needle);
    }
}
