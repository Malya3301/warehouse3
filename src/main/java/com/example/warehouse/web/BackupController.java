package com.example.warehouse.web;

import com.example.warehouse.service.BackupControl;
import com.example.warehouse.web.dto.Breadcrumb;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/admin/backups")
@RequiredArgsConstructor
public class BackupController {
    private final BackupControl backupControl;

    @GetMapping
    public String page(ModelMap model) {
        model.addAttribute("backup", backupControl.status());
        model.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Резервные копии")));
        return "admin/backups";
    }

    @PostMapping
    public String request(RedirectAttributes redirect) {
        switch (backupControl.request()) {
            case ENQUEUED -> redirect.addFlashAttribute("success", "Запрос принят. Копия появится после завершения.");
            case ALREADY_PENDING -> redirect.addFlashAttribute("warning", "Резервное копирование уже запрошено или идёт.");
            case UNAVAILABLE -> redirect.addFlashAttribute("error", "Сервис бэкапов недоступен. Проверьте контейнер backup.");
        }
        return "redirect:/admin/backups";
    }
}
