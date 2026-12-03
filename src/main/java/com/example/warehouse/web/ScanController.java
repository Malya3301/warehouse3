package com.example.warehouse.web;

import com.example.warehouse.security.WarehousePermissions;
import com.example.warehouse.service.ScanService;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.web.dto.ScanResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.List;

/**
 * Сканер (шаг 6): общий поиск по коду + страница «Сканер».
 *
 * /api/scan/{code} — JSON для страниц, которые сканируют в фоне (приёмка, выгрузка).
 * /scan            — страница поиска, ?kiosk=1 — режим для первого этажа (без меню, крупный шрифт).
 */
@Controller
@RequiredArgsConstructor
@Slf4j
public class ScanController {

    private final ScanService scanService;

    /** Поиск по коду. Неизвестный/нерозданный код — это found=false, а не ошибка. */
    @GetMapping("/api/scan/{code}")
    @ResponseBody
    public ResponseEntity<ScanResult> scanApi(@PathVariable String code, Authentication authentication) {
        return ResponseEntity.ok(scanService.scan(code, WarehousePermissions.representativeUsername(authentication)));
    }

    @GetMapping("/scan")
    public String scannerPage(@RequestParam(value = "kiosk", defaultValue = "0") String kiosk,
                              @RequestParam(value = "code", required = false) String code,
                              ModelMap modelMap) {
        boolean kioskMode = "1".equals(kiosk) || "true".equalsIgnoreCase(kiosk);

        modelMap.addAttribute("kiosk", kioskMode);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Сканер")));

        // Страница сама проверит переданный код через тот же API, что и при сканировании.
        if (code != null && !code.isBlank()) {
            modelMap.addAttribute("initialCode", code.trim());
        }
        return "scan/index";
    }
}
