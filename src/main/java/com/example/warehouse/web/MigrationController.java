package com.example.warehouse.web;

import com.example.warehouse.service.LegacyColorMigrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/admin/migrate")
@RequiredArgsConstructor
@Slf4j
public class MigrationController {

    private final LegacyColorMigrationService migrationService;

    @PostMapping("/colors")
    public ResponseEntity<?> migrateColors() {
        try {
            log.warn("!!! ЗАПУЩЕНА МИГРАЦИЯ УСТАРЕВШИХ ЦВЕТОВ !!!");
            migrationService.migrateLegacyColors();
            return ResponseEntity.ok(Map.of("ok", true, "message", "Миграция цветов успешно завершена. Проверьте данные."));
        } catch (Exception e) {
            log.error("Ошибка при миграции цветов", e);
            return ResponseEntity.internalServerError().body(Map.of(
                    "ok", false, "message", "Не удалось выполнить миграцию цветов. Проверьте журнал приложения."));
        }
    }
}
